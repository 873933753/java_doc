# 在 missu 中用 RocketMQ 处理订单超时

项目使用 Java 8、Spring Boot 2.2.2 和 rocketmq-client 5.3.2。下面沿用已有的 DefaultMQProducer 和 DefaultMQPushConsumer，无需加依赖。示例为分步修改片段，按所在类合并，省略常规 import。

下单事务提交 → 发送一条延迟消息 → 到期按订单 ID 查库 → 尝试取消 → 成功后恢复 SKU 库存、解绑定该订单的券 → 事务提交 → 确认消费。

**一条消息就能触发两项归还。** 沿用 Redis 过期键的格式 `uid,oid,couponId`，由 `OrderMessageBO` 解析。比如 `10,1001,3` 表示用户 10 的订单 1001 使用了优惠券 3，`10,1002,-1` 表示订单 1002 没有用券。消费者只调用一次 `orderCancelService.cancel(messageBO)`，由这个事务入口协调取消订单、恢复库存和退券。

## 1. 复用 OrderCancelService 的两个 cancel 重载方法

项目的 `respoitory/OrderRepository.java` 已有到期判断，但当前 JPQL 使用的 `CURRENT_TIMESTAMP` 在本项目 MySQL 中只精确到秒。订单的 `expired_time` 为 `datetime(3)`，建议改用下面的 MySQL 原生查询，保留毫秒精度。**这是建议修改的示例，尚未应用到 Java 源码。** 第 6.5 节记录了订单 290 的实际排查过程。

```java
@Modifying
@Query(value = "UPDATE `order` SET status = 5 " +
       "WHERE id = :oid AND status = 1 AND expired_time <= CURRENT_TIMESTAMP(3)",
       nativeQuery = true)
int cancelOrder(@Param("oid") Long oid);
```

### 为什么收到了延迟消息，还要判断订单是否到期？

假设用户 12:00 下单，支付期限是 3600 秒，订单到 13:00 才过期。如果生产者还在用测试时的 30 秒延迟，消费者可能在 12:00:30 就收到消息。此时订单仍是待支付状态，只检查订单 ID 和状态就会提前取消订单。

**RocketMQ 负责提醒应用检查订单，数据库根据支付截止时间决定能否取消。** 在同一条 UPDATE 中判断时间、检查状态并修改状态，只有更新了 1 行的事务才能继续归还库存和优惠券。

### `expired_time <= CURRENT_TIMESTAMP(3)` 比较的是哪两个时间？

- **左边是订单的支付截止时间。** `OrderService.placeOrder()` 用 `CommonUtil.addSomeSeconds(now, payTimeLimit).getTime()` 算出截止时间，再通过 `.expiredTime(expiredTime)` 保存到订单。JPQL 中的 `o` 是 `Order` 实体的别名，`o.expiredTime` 对应数据库的 `expired_time` 列。
- **右边是数据库执行语句时的当前日期和时间。** 原查询使用 [JPQL 内置的 CURRENT_TIMESTAMP](https://jakarta.ee/specifications/persistence/3.1/jakarta-persistence-spec-3.1#datetime-functions)，无需像 `:oid` 那样传参。建议写法中的 `(3)` 指定保留三位小数，即毫秒。这里用 `nativeQuery = true` 让 MySQL 解析该语法，所以查询中使用实际表名和列名。项目用 Java 计算截止时间，用数据库判断是否到期，还需确保两端时钟同步、时区配置一致。

可以在 MySQL 中用下面的只读查询观察比较结果。把 1001 换成实际订单 ID。

```sql
SELECT id, status, expired_time,
       CURRENT_TIMESTAMP(3) AS db_now,
       expired_time <= CURRENT_TIMESTAMP(3) AS is_expired
FROM `order`
WHERE id = 1001;
```

以同一天 13:00 到期的订单为例，`<=` 表示刚好到达截止时间也算过期。

| 数据库时间 | 当前订单状态 | is_expired | cancelOrder 更新行数 |
| --- | --- | --- | --- |
| 12:00:30 | 待支付 | 0 | 0，仍可支付 |
| 13:00:00 | 待支付 | 1 | 1，取消并归还资源 |
| 13:00:05 | 已取消 | 1 | 0，重复消息不会再次归还 |
| 13:00:05 | 已支付 | 1 | 0，已支付订单保持原状态 |

**消息提前到达怎么办？** 更新 0 行只能说明条件未全部满足。按第 4 步的写法，消费者正常返回 `CONSUME_SUCCESS` 后，RocketMQ 不会在 13:00 自动再提醒一次。第 2 步通过自动换算避免手动配置不一致，第 5 步的补偿扫描负责再次检查已到期的待支付订单。

### 按订单归还优惠券和库存

假设订单 A（1001）超时后退回了优惠券 3，用户随后用这张券下了订单 B（1002）。如果订单 A 的消息再次触发退券，只检查 `c.orderId is not null` 仍会匹配订单 B。加上 `c.orderId = :oid` 后，传入 1001 就不会改动绑定到 1002 的券。这个等值条件也排除了空值，可以省略原来的非空判断。

复用 `respoitory/UserCouponRepository.java` 已有的 `returnBack`。`CouponBackServie` 从消息中取出三个 ID，遇到 `couponId == -1` 直接跳过退券。用券时，下面的查询只会更新仍绑定本订单、属于该用户且已使用的那张券。

```java
@Modifying
@Query("update UserCoupon c set c.status = 1, c.orderId = null " +
       "where c.couponId = :couponId and c.userId = :uid " +
       "and c.status = 2 and c.orderId = :oid")
int returnBack(Long couponId, Long uid, Long oid);
```

### 写 `@Param` 和直接写参数有什么区别？

上面的 JPQL 有三个命名参数。下面两种方法签名任选一种，保留上面的 `@Modifying` 和 `@Query`。显式绑定时导入 `org.springframework.data.repository.query.Param`。

```java
// 显式绑定。即使 Java 形参叫 orderId，也能匹配查询里的 :oid
int returnBack(@Param("couponId") Long couponId,
               @Param("uid") Long userId, @Param("oid") Long orderId);

// 按形参名绑定。编译后必须能读到三个形参名
int returnBack(Long couponId, Long uid, Long oid);
```

Java 编译器的 `-parameters` 选项可以把形参名保留在 class 文件中。项目当前编译出的 `UserCouponRepository.class` 中能读到 `returnBack` 的三个形参名 `couponId`、`uid`、`oid`，正好匹配查询中的占位符，所以该方法可以省略注解。显式写 `@Param` 后，绑定就不依赖编译产物是否保留这些名字。详见 [Spring Data JPA 命名参数说明](https://docs.spring.io/spring-data/jpa/docs/2.2.3.RELEASE/reference/html/#jpa.named-parameters)。

**注意消息字段和方法实参的顺序。** 消息 `10,1001,3` 按用户、订单、优惠券排列。调用仓库方法时按优惠券、用户、订单传入，即 `userCouponRepository.returnBack(3L, 10L, 1001L)`。三个参数都是 Long，顺序写错也能通过编译，注解不会自动纠正。

### 在同一个事务中取消订单、恢复库存和退券

下面是 `service/OrderCancelService.java` 当前的核心逻辑，省略已注入的 `orderRepository` 和 `skuRepository`。外层方法负责事务和退券，内层方法用布尔值告诉外层本次是否成功取消订单并恢复了库存。

```java
@Autowired
private CouponBackServie couponBackServie;

@Transactional
public void cancel(OrderMessageBO messageBO) {
    if (messageBO.getOrderId() <= 0) {
        throw new ServerErrorException(9999);
    }
    boolean success = this.cancel(messageBO.getOrderId());
    if (success) {
        couponBackServie.returnBack(messageBO);
    }
}

public boolean cancel(Long oid) {
    Order order = orderRepository.findById(oid)
            .orElseThrow(() -> new ServerErrorException(9999));
    int res = orderRepository.cancelOrder(oid);
    if (res != 1) {
        return false;
    }
    order.getSnapItems().forEach(i -> {
        int result = skuRepository.recoverStock(i.getId(), i.getCount().longValue());
        if (result != 1) {
            throw new ServerErrorException(9999);
        }
    });
    return true;
}
```

**为什么消费者必须传入整个 messageBO？** Spring 在外部调用 `cancel(OrderMessageBO)` 时开启事务，内部的 `this.cancel(Long)` 在同一个事务中执行。直接调用 `cancel(Long)` 会绕过外层事务和退券步骤。当前源码中这个重载是 public，若仅供类内调用，可以改为 private。

- 扣库存用的是 OrderService.reduceStock 里的 getId()，恢复也要用同一个 SKU ID。原来的 getSpuId() 指向商品，可能把库存加到别的规格。
- 两个消费者同时处理同一订单，只有成功将状态从 1 改为 5 的事务能继续。若库存更新失败，抛出运行时异常，状态更新也回滚，下次还能重试。不要在消费者里再单独调用 CouponBackServie.returnBack。
- 当前 `CouponBackServie` 没有检查退券更新行数。若用券订单要求必须退回一张券，可在有券分支检查 `returnBack` 的返回值，更新行数不等于 1 时抛出运行时异常。单纯更新 0 行不会自动触发事务回滚。

## 2. 配置延迟和业务主题

### 只配置支付秒数，让生产者自动选择延迟等级

`OrderService` 和 `OrderController` 已经读取 `missu.order.pay-time-limit`。让 `ProducerSchedule` 读取同一个值，YAML 中就不需要额外维护 `rocketmq.timeout-level`。下单时计算的截止时间、接口展示的支付期限和 MQ 延迟都取自同一项配置。

| Spring 环境 | 配置文件 | pay-time-limit（秒） | 自动选出的等级 |
| --- | --- | --- | --- |
| 开发联调 | `config/application-dev.yml` | 30 | 4 |
| 生产 | `config/application-prod.yml` | 3600 | 17 |

在 `src/main/resources` 下分别合并以下配置。开发文件已经有 `missu.order`，直接修改原值即可。

```yaml
# config/application-dev.yml
missu:
  order:
    pay-time-limit: 30
```

```yaml
# config/application-prod.yml
missu:
  order:
    pay-time-limit: 3600
```

当前 `application.yml` 默认启用 `dev`。生产部署时用环境变量 `SPRING_PROFILES_ACTIVE=prod` 选择生产配置，并确保该环境单独提供数据库、RocketMQ 等其他必要配置。切换环境后重启应用即可，无需手改延迟等级。

在 `manager/rocketmq/ProducerSchedule.java` 中加入下面的字段和方法。Spring 启动时会把支付秒数传给带 `@Value` 的方法，在生产者的 `@PostConstruct` 执行前完成换算。

```java
private int timeoutLevel;

@Value("${missu.order.pay-time-limit}")
public void setPayTimeLimit(int seconds) {
    switch (seconds) {
        case 30:
            timeoutLevel = 4;
            break;
        case 3600:
            timeoutLevel = 17;
            break;
        default:
            throw new IllegalArgumentException(
                    "missu.order.pay-time-limit 仅支持 30 或 3600 秒，当前值为 " + seconds);
    }
}
```

`setDelayTimeLevel` 接收等级序号，不能直接传秒数。上表采用 RocketMQ 经典默认等级，需核对两个环境的 Broker 配置 `messageDelayLevel`。示例只允许当前使用的两种时长，误填其他值会在启动时明确报错。以后要支持新时长，先核对 Broker 等级，再增加对应的 `case`。

### 配置业务主题

开发环境已将连通性测试和订单超时消息分到两个主题。下面摘录 `config/application-dev.yml` 的相关配置，省略了环境各自的 `name-addr`。部署到其他环境时也要提供这些配置，并确认 Broker 上已有对应主题。

```yaml
rocketmq:
  topic: test_topic
  timeoutTopic: ORDER_TIMEOUT
  timeoutTag: ORDER_TIMEOUT_TAGS
  producer:
    group: order-producer-group
  consumer:
    consumer-group: test-consumer-group
    timeout-group: order-timeout-consumer-group
```

- **连通性测试**使用 `rocketmq.topic`。目前 `TestController` 的 `/push` 和只打印消息的 `ConsumerSchedule` 都使用 `test_topic`。
- **订单超时**使用 `rocketmq.timeoutTopic` 和 `rocketmq.timeoutTag`，由第 4 步新增的消费者使用独立的 `rocketmq.consumer.timeout-group` 订阅。

## 3. 在下单提交后发送

### Message 构造方法的四个参数

项目里的 `ProducerSchedule.sendOrderTimeout` 使用 `Message(String topic, String tags, String keys, byte[] body)`。以用户 10 用优惠券 3 下单 1001 为例。

| 构造参数 | 传入的值 | 用途 | 消费端读取方式 |
| --- | --- | --- | --- |
| `topic` | `ORDER_TIMEOUT` | 指定消息发往哪个主题，消费者订阅同一主题 | `msg.getTopic()` |
| `tags` | `ORDER_TIMEOUT_TAGS` | 在主题内标记消息类别，消费者可按标签筛选 | `msg.getTags()` |
| `keys` | `"1001"` | 用业务订单 ID 查询和追踪消息，排查订单超时问题 | `msg.getKeys()` |
| `body` | `"10,1001,3"` 的 UTF-8 字节数组 | 携带用户 ID、订单 ID、优惠券 ID，供 `OrderMessageBO` 解析 | `new String(msg.getBody(), StandardCharsets.UTF_8)` |

**为什么 Key 和 Body 都包含订单 ID？** 排查问题时可以按 Topic 和 Key 查消息。消费时需要读取完整的 Body，仅传 `"1001"` 会让 `OrderMessageBO` 缺少两个字段。无券也要保留第三个字段，例如 `"10,1001,-1"`。

Key 由业务代码指定，`msg.getMsgId()` 返回 RocketMQ 的消息标识。相同 Key 可以对应多条消息，防止重复归还依靠第 1 步的订单状态更新。延迟等级通过构造后的 `setDelayTimeLevel(timeoutLevel)` 单独设置。

### 发送订单超时消息

下面是 `ProducerSchedule.java` 已有的业务发送逻辑。订单消息使用第 2 步计算出的 `timeoutLevel`，供 `TestController` 测连通性的 `send()` 仍固定为 30 秒。

```java
@Value("${rocketmq.timeoutTopic}")
private String timeoutTopic;

@Value("${rocketmq.timeoutTag}")
private String timeoutTag;

public void sendOrderTimeout(Long uid, Long oid, Long couponId) throws Exception {
    String key = oid.toString();
    String body = uid + "," + oid + "," + couponId;
    Message msg = new Message(timeoutTopic, timeoutTag, key,
            body.getBytes(StandardCharsets.UTF_8));
    msg.setDelayTimeLevel(timeoutLevel);
    SendResult result = producer.send(msg);
    if (result.getSendStatus() != SendStatus.SEND_OK) {
        throw new IllegalStateException("超时消息发送失败 " + result.getSendStatus());
    }
}
```

### 为什么要等事务提交后再发消息？

`OrderService.placeOrder()` 上的 `@Transactional` 管理创建订单、扣库存和核销优惠券的数据库事务。普通的 `producer.send()` 不参与这个事务。如果先发消息，随后数据库提交失败，订单会回滚，Broker 却仍可能在 30 秒后投递一条找不到订单的消息。

**下单时先注册回调，数据库提交成功后再执行回调。** 如果事务回滚，Spring 就不会调用 `afterCommit()`。

### 在 OrderService 中封装 sendToRocketMQ()

在 `OrderService` 类上添加 Lombok 的 `@Slf4j` 生成日志对象 `log`。从 `org.springframework.transaction.support` 包导入 `TransactionSynchronizationManager` 和 `TransactionSynchronizationAdapter`，再添加以下字段和方法。

```java
@Autowired
private ProducerSchedule producerSchedule;

private void sendToRocketMQ(Long uid, Long oid, Long couponId) {
    // 此时仍在下单事务中，只注册回调
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronizationAdapter() {
            @Override
            public void afterCommit() {
                // 执行到这里时，订单已经提交
                try {
                    producerSchedule.sendOrderTimeout(uid, oid, couponId);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    log.error("发送超时消息被中断，订单 {}", oid, e);
                } catch (Exception e) {
                    log.error("超时消息发送失败，等待补偿，订单 {}", oid, e);
                }
            }
        });
}
```

在 `placeOrder()` 核销优惠券之后，把原来的 `this.sendToRedis(...)` 换成第一行，保留原来的返回语句。

```java
this.sendToRocketMQ(uid, order.getId(), couponId);
return order.getId();
```

- `registerSynchronization(...)` 把回调对象登记到当前事务。它依赖已启用的事务同步，因此应在 Spring 管理的下单事务内调用。这个私有方法自身不会开启事务。
- `new TransactionSynchronizationAdapter() { ... }` 创建了一个匿名内部类。适配器已经提供了各阶段的默认实现，这里只需重写 `afterCommit()`。类似于注册 MQ 监听器，注册时先告诉框架将来要执行什么，触发时才运行方法体。
- **为什么这里没有写 final？** Java 8 允许匿名内部类读取未被重新赋值的局部变量或参数。`placeOrder()` 里的 `couponId` 先赋值为 `-1L`，用券时又会改成实际 ID。若把回调直接写在原方法里，需要先用 `final Long messageCouponId = couponId;` 保存最终值。提取方法后，三个形参都没有重新赋值，可以直接使用。

### return 和 afterCommit() 谁先执行？

假设 Controller 通过 Spring 代理调用 `placeOrder()`，并由它开启最外层事务，成功下单时的顺序如下。

```text
Controller 调用 placeOrder()
  → Spring 代理开启数据库事务
  → 创建订单、扣库存、核销优惠券
  → sendToRocketMQ() 注册回调后返回
  → placeOrder() 执行 return，把订单 ID 交给 Spring 代理
  → Spring 提交数据库事务
  → Spring 调用 afterCommit()，生产者发送延迟消息
  → Spring 代理把订单 ID 返回给 Controller
```

所以，`placeOrder()` 中的 `return` 先执行，Controller 在回调结束后才拿到结果。如果该方法加入了已有事务，回调要等最外层事务提交才执行。这里的回调默认仍在当前请求线程上运行，发送消息需要等待 Broker 响应，但无需等到 30 秒后消费者处理订单。

| Spring 事务回调 | 触发时机 |
| --- | --- |
| `beforeCommit()` | 准备提交时，后续仍可能回滚 |
| `beforeCompletion()` | 事务结束前，提交和回滚路径都可能调用 |
| `afterCommit()` | 仅在事务成功提交后调用，适合本例发送消息 |
| `afterCompletion(int status)` | 事务结束后调用，可通过状态区分提交、回滚或结果未知 |

### 发送失败为什么要捕获异常？

`sendOrderTimeout()` 声明了 `throws Exception`，重写的 `afterCommit()` 不能额外声明该受检异常，因此在回调里处理。捕获 `InterruptedException` 时调用 `Thread.currentThread().interrupt()` 恢复线程中断标记。日志里的 `{}` 会替换成订单 ID，最后的 `e` 用来记录异常堆栈。

**回调执行时订单已经提交。** 此时抛出异常无法撤销订单，还可能让接口返回失败，导致用户误以为下单失败。示例会记录异常并让接口返回订单 ID。

**记录日志不会自动补发消息。** 如果提交后应用宕机，或 Broker 暂时不可用，订单仍可能没有对应的延迟消息。第 5 步的补偿扫描需要另行实现，用来查找并处理已超时的待支付订单。详见 [Spring 事务同步回调文档](https://docs.spring.io/spring-framework/docs/5.2.2.RELEASE/javadoc-api/org/springframework/transaction/support/TransactionSynchronization.html)。

## 4. 保留测试监听器，新增订单超时消费者

原来的 `ConsumerSchedule.messageListener()` 和 `run()` 保持不变。新增 [OrderTimeoutConsumer.java](src/main/java/com/tang/missu/manager/rocketmq/OrderTimeoutConsumer.java)，两个消费者随同一个应用启动。

| 用途 | 消费组 | 订阅 | 收到消息后 |
| --- | --- | --- | --- |
| 连通性测试 | `test-consumer-group` | `test_topic` 下的所有标签 | 打印 `/push` 发送的 `testOrderId` |
| 订单超时 | `order-timeout-consumer-group` | `ORDER_TIMEOUT` 下的 `ORDER_TIMEOUT_TAGS` | 解析 `uid,oid,couponId` 并调用事务服务 |

**为什么分两个消费组？** 同组消费者需要保持订阅一致。这里两条链路订阅的主题和处理逻辑都不同，各自创建一个 `DefaultMQPushConsumer`，各用一个组。测试消息不会进入退券和库存归还逻辑。

```java
@Slf4j
@Configuration
public class OrderTimeoutConsumer implements MessageListenerConcurrently {
    private final OrderCancelService orderCancelService;

    public OrderTimeoutConsumer(OrderCancelService orderCancelService) {
        this.orderCancelService = orderCancelService;
    }

    @Bean(initMethod = "start", destroyMethod = "shutdown")
    public DefaultMQPushConsumer orderTimeoutMessageListener(
            @Value("${rocketmq.consumer.timeout-group}") String group,
            @Value("${rocketmq.name-addr}") String namesrvAddr,
            @Value("${rocketmq.timeoutTopic}") String topic,
            @Value("${rocketmq.timeoutTag}") String tag) throws MQClientException {
        DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(group);
        consumer.setNamesrvAddr(namesrvAddr);
        consumer.subscribe(topic, tag);
        consumer.setConsumeMessageBatchMaxSize(1);
        consumer.registerMessageListener(this);
        return consumer;
    }

    @Override
    public ConsumeConcurrentlyStatus consumeMessage(List<MessageExt> messages,
                                                     ConsumeConcurrentlyContext context) {
        for (MessageExt msg : messages) {
            try {
                String body = new String(msg.getBody(), StandardCharsets.UTF_8);
                orderCancelService.cancel(new OrderMessageBO(body));
            } catch (Exception e) {
                log.error("处理订单超时消息失败，msgId={}, key={}", msg.getMsgId(), msg.getKeys(), e);
                return ConsumeConcurrentlyStatus.RECONSUME_LATER;
            }
        }
        return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
    }
}
```

### 没有 run()，是谁启动消费者，又是谁调用 consumeMessage()？

**Spring 负责启动消费者，RocketMQ 客户端负责在收到消息时调用监听器。** 旧代码里的 `run()` 只在启动时调用一次。即使它已经返回，启动好的消费者仍会继续接收消息。

| 阶段 | 测试消费者 ConsumerSchedule | 订单消费者 OrderTimeoutConsumer |
| --- | --- | --- |
| 创建 | Spring Boot 调用 `run()`，再由它调用 `messageListener()` | Spring 调用带 `@Bean` 的 `orderTimeoutMessageListener()` |
| 注册 | 把 Lambda 传给 `registerMessageListener(...)` | 把当前监听器对象传给 `registerMessageListener(this)` |
| 启动 | 代码显式调用 `consumer.start()` | Spring 按 `initMethod = "start"` 调用返回对象的 `start()` |
| 收到消息 | RocketMQ 客户端执行 Lambda，打印消息 | RocketMQ 客户端调用 `consumeMessage()`，执行超时业务 |
| 关闭 | 原方法未显式配置关闭逻辑 | Spring 按 `destroyMethod = "shutdown"` 关闭消费者 |

**为什么可以传 `this`？** 在配置方法中，`consumer` 是接收消息的 `DefaultMQPushConsumer`，`this` 是实现了 `MessageListenerConcurrently` 接口的 `OrderTimeoutConsumer`。下面两行等价于源码中的 `consumer.registerMessageListener(this)`。

```java
MessageListenerConcurrently listener = this;
consumer.registerMessageListener(listener);
```

旧代码的 Lambda 也实现了这个接口，只是省略了方法名。把它展开成匿名内部类，就能看见同一个 `consumeMessage()` 方法。下面仅用于对照，不需要再注册一次。

```java
consumer.registerMessageListener(new MessageListenerConcurrently() {
    @Override
    public ConsumeConcurrentlyStatus consumeMessage(
            List<MessageExt> messages, ConsumeConcurrentlyContext context) {
        for (MessageExt msg : messages) {
            System.out.println(new String(msg.getBody(), StandardCharsets.UTF_8));
        }
        return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
    }
});
```

**跟踪一条订单消息。** 假设收到 `10,1001,3`，可以沿着下面的顺序在 IDEA 中打断点。

```text
RocketMQ 客户端调用 OrderTimeoutConsumer.consumeMessage()
  → msg.getBody() 解码得到 "10,1001,3"
  → new OrderMessageBO(body) 解析出用户 10、订单 1001、优惠券 3
  → orderCancelService.cancel(messageBO) 进入事务
  → cancelOrder(1001L) 更新 1 行才恢复库存和退券
  → 事务正常返回后，监听器返回 CONSUME_SUCCESS
```

解析失败或事务抛出异常时，监听器返回 `RECONSUME_LATER`，由 RocketMQ 安排重试。已支付或已取消的订单也会正常返回，所以看到 `CONSUME_SUCCESS` 只能说明这次消费已处理，还要查数据库确认是否实际归还了资源。

### 订单 A 只发了一次，为什么消费者可能处理两次？

业务代码只调用一次 `send()`，同一笔订单仍可能被处理多次。常见情况有三种。

| 发生在哪一步 | 订单 A 发生了什么 | 为什么会重复 |
| --- | --- | --- |
| 生产者发送 | Broker 已保存消息，但发送响应在网络中丢失 | 生产者超时后重试，Broker 可能保存了两条关于 A 的消息 |
| 消费者提交事务后 | MySQL 已提交取消和归还操作，应用在消费进度保存前宕机 | 重启后，同一条消息可能再次投递 |
| 消费者处理失败 | 监听器捕获异常并返回 `RECONSUME_LATER` | 集群消费模式下，RocketMQ 会安排稍后重试 |

**数据库提交和 MQ 保存消费进度是两个独立操作。** 第二种情况中，第一次处理已经把 A 的状态从 1 改成 5。再次处理时，`cancelOrder(1001L)` 更新 0 行，方法直接返回，库存和券都不会再退。即使有人单独调用退券方法，`c.orderId = :oid` 也能保护后来绑定给 B 的券。

第三种情况中，如果第一次处理因运行时异常整笔回滚，A 仍然待支付，重试就能重新完成取消和归还。这样无论处理几次，最终只归还一次，这就是本例中的**幂等性**。参见 [RocketMQ 官方最佳实践](https://rocketmq.apache.org/zh/docs/4.x/bestPractice/01bestpractice/)。

## 5. 上线前处理三个边界

1. **漏发和早到。** 事务提交后、消息发出前应用可能宕机。建议开启 `@EnableScheduling`，用独立的定时 Bean 按 MySQL 条件 `status = 1 AND expired_time <= CURRENT_TIMESTAMP(3)` 分批查询订单。读取用户 ID 和订单 ID，再按这两个 ID 查询绑定的已使用优惠券，确认无券时填 `-1`。按 `uid,oid,couponId` 重建消息体，逐单调用 `orderCancelService.cancel(new OrderMessageBO(body))`。查询失败时记录告警并重试，不能当作无券处理。按订单 ID 游标翻页，每单单独捕获异常。该补偿任务需要另行实现。
2. **支付回调。** WxPaymentNotifyService.deal 允许把已取消订单改成已支付，updateStatusByOrderNo 也没有旧状态条件。这样会出现已付款但库存和券已退的订单。支付更新应使用 where orderNo = :orderNo and status = 1，更新 0 行后按最新状态处理。已支付的重复通知按幂等成功处理，已取消但确实收款的订单要持久记录并进入核实、退款或重新占用资源流程。接真实支付时，超时释放前还要处理微信查单、关单结果，状态不明时暂缓释放并重试。
3. **停用旧链路。** 先确保补偿扫描能覆盖历史订单，再停止写入 Redis 超时键，停用 manager/redis/MessageListenerConfiguration 里的过期监听注册。过渡期间保留 `TopicMessageListenner` 目前的写法，只调用 `orderCancelService.cancel(messageBO)`。最后清理不再引用的旧方法和变量，保留其他用途的 Redis。

## 6. 用 30 秒做一次完整联调

**通过标准**：用测试账号买 1 件商品并使用优惠券，保持未支付。确认订单消息到达 `OrderTimeoutConsumer`，消费事务提交后订单已取消，库存和优惠券均恢复到下单前的状态。

### 6.1 启动前检查

- [ ] 使用 `dev` 环境和测试数据库，确认 MySQL、Redis、RocketMQ NameServer 和 Broker 可连接。项目仍注册了 Redis 过期监听器。
- [ ] 确认 `missu.order.pay-time-limit` 为 `30`，Broker 的第 4 级延迟为 30 秒。确认 `ORDER_TIMEOUT` 主题已存在或 Broker 允许自动创建主题。
- [ ] 在 IDEA 中以 Debug 模式启动应用，确认 Spring Boot 监听 `8081`，启动日志没有连接异常。`/push` 只验证 `test_topic`，本次测试直接走下单接口。

### 6.2 在 IDEA 中设置四个断点

| 顺序 | 断点位置 | 要观察的值 |
| --- | --- | --- |
| 1 | [OrderService.afterCommit()](src/main/java/com/tang/missu/service/OrderService.java#L265) 内调用生产者的那一行 | 下单事务已提交，检查用户、订单、优惠券三个 ID |
| 2 | [ProducerSchedule.sendOrderTimeout()](src/main/java/com/tang/missu/manager/rocketmq/ProducerSchedule.java#L134) 中的 `producer.send(message)` | Topic 为 `ORDER_TIMEOUT`，Tag 为 `ORDER_TIMEOUT_TAGS`，等级为 4。单步执行后检查 `result.getSendStatus()` 是否为 `SEND_OK` |
| 3 | [OrderTimeoutConsumer.consumeMessage()](src/main/java/com/tang/missu/manager/rocketmq/OrderTimeoutConsumer.java#L50) 中解析消息体的位置 | 消息 Key 应为本次订单 ID，解码后内容与发送时相同，例如 `10,1001,3` |
| 4 | [OrderCancelService.cancel(Long)](src/main/java/com/tang/missu/service/OrderCancelService.java#L51) 中的 `cancelOrder(oid)` | 单步执行后，首次取消到期未支付订单应得到 `res == 1`，随后恢复库存并退券 |

建议将断点的 Suspend 选为 Thread，查看变量后及时继续运行。长时间暂停会影响计时。验证实际延迟时可关闭断点再测一笔。

### 6.3 下单后保持未支付

1. 选择库存充足、没有其他人同时操作的测试 SKU 和一张符合条件的券。先执行下方库存和优惠券查询，记录初始值。
2. 使用已有登录凭证和有效的下单请求体，向 `POST http://localhost:8081/v1/order` 提交一笔订单。购买 1 件，使用选定的优惠券，**不要付款**。
3. 记下接口返回的 `id`，立即执行下方三条查询。确认库存已经扣减、券已绑定当前订单。接口返回 ID 不能证明消息已经发送成功。
4. 从消息发出开始等待约 30 秒，给投递和消费留几秒余量。命中消费断点后继续运行，等事务提交再用相同 SQL 复查。

```mermaid
flowchart TD
    A[下单并扣库存、核销券] --> B[提交事务]
    B --> C[afterCommit 发送延迟消息]
    C --> D[RocketMQ 等待约 30 秒]
    D --> E[consumeMessage 解析消息]
    E --> F{成功取消到期未支付订单？}
    F -->|更新 1 行| G[恢复 SKU 库存并归还优惠券]
    F -->|更新 0 行| H[跳过归还]
    G --> I[事务提交后确认消费]
    H --> I
```

### 6.4 对照数据库结果

在测试库执行以下只读查询。将订单 ID 1001、SKU ID 123、用户 ID 10、优惠券 ID 3 换成本次实际值。

```sql
SELECT id, status, expired_time, CURRENT_TIMESTAMP(3) AS db_now
FROM `order` WHERE id = 1001;
SELECT id, stock FROM sku WHERE id = 123;
SELECT user_id, coupon_id, status, order_id
FROM user_coupon WHERE user_id = 10 AND coupon_id = 3;
```

| 检查项 | 下单前 | 下单成功后 | 超时消费事务提交后 |
| --- | --- | --- | --- |
| 订单 `status` | 尚未创建 | 1（待支付） | 5（已取消） |
| SKU `stock` | 100（示例） | 99 | 100 |
| 优惠券 `status` | 1（未使用） | 2（已使用） | 1（未使用） |
| 优惠券 `order_id` | NULL | 本次订单 ID | NULL |

### 6.5 未通过时按执行顺序排查

| 现象 | 优先检查 |
| --- | --- |
| 下单成功但没有发出消息 | 检查 `afterCommit()` 是否执行、发送异常日志和 `SendResult`。第 5 步的补偿任务尚未实现，漏发后不会自动补发 |
| 发送成功但没有进入消费断点 | 用订单 ID 作为 Key 在 `ORDER_TIMEOUT` 中查消息，核对 NameServer、标签、消费组和在线消费者实例 |
| 收到消息但订单没有取消 | 检查 `res`、订单状态以及 `expired_time <= db_now` 是否成立 |
| 订单已取消但资源未恢复 | 确认消费事务已结束，核对订单快照中的 SKU ID、退券的三个参数和更新行数。当前退券更新 0 行不会自动抛出异常 |

#### 实例复盘：订单 290 已过期，为什么取消 SQL 更新了 0 行？

2026 年 12 月 17 日，订单 290 下单后一直未支付。Hibernate 日志中出现了 `UPDATE ... SET status = 5`，后面却没有恢复库存的 SQL。**打印 UPDATE 只能说明执行了这条语句，能否取消要看受影响行数。**

| 排查证据 | 结果 |
| --- | --- |
| 订单的 `placed_time` 和 `expired_time` | 18:31:50.468 下单，18:32:20.468 到期，支付期限正好 30 秒 |
| MySQL `performance_schema.events_statements_history` | 取消语句中的 ID 为 290，`MYSQL_ERRNO = 0`，`ROWS_AFFECTED = 0` |
| 同类取消语句的 `LAST_SEEN` | 18:32:20.874918，约在截止时间后 407 毫秒 |

问题出在同一秒内的比较。原条件把截止时间 `18:32:20.468` 和秒级当前时间 `18:32:20.000` 比较，结果为假。如果消息在下一秒才处理，原条件又可能成立，因此这个问题不一定每次都出现。

下面的只读 SQL 用固定时间还原现场，过几天再执行也能看到相同结果。直接用现在的时间查旧订单，两个条件往往都已成立，无法复现当时的差异。

```sql
SELECT expired_time <= '2026-12-17 18:32:20.000' AS matched_seconds,
       expired_time <= '2026-12-17 18:32:20.874' AS matched_millis
FROM (SELECT CAST('2026-12-17 18:32:20.468' AS DATETIME(3)) AS expired_time) AS sample;
```

预期结果为 `matched_seconds = 0`、`matched_millis = 1`。

**为什么再等几分钟也没取消？** `cancelOrder(290L)` 更新 0 行，内层 `cancel(Long)` 返回 `false`，跳过库存恢复，外层也跳过退券。整个过程没有抛出异常，监听器按现有逻辑返回 `CONSUME_SUCCESS`。时间继续流逝不会触发这条消息自动重试。

**修复和复测。** 保留待支付和到期两个条件，按第 1 步统一毫秒精度。若继续使用 JPQL，也可以改为 `o.expiredTime <= :now`，由 Java 传入 `new Date()`。修改后用新订单复测，确认首次到期更新 1 行、重复消费更新 0 行。真正提前到达的消息仍需第 5 步的补偿机制。修复查询本身不会重新处理此前已确认的消息，历史订单需单独核对支付状态后再补偿。

### 6.6 其他联调场景

| 操作 | 预期结果 |
| --- | --- |
| 下单买 2 件并用券，保持未支付 | 库存先减 2，券状态变 2 并绑定订单。到期消费后订单为 5，库存恢复，券为 1 且 orderId 为空 |
| 30 秒内完成支付 | 到期后订单仍为 2，库存和券保持已扣状态 |
| 对已取消订单再发一次相同消息 | 库存不再增加。若原券已用于新订单，新绑定不受影响 |
| 无券订单超时，消息体为 `10,1002,-1` | 订单取消，库存恢复，跳过退券 SQL |
| 测试环境在恢复库存后临时抛出运行时异常 | 订单和库存都回滚，移除故障后重试只恢复一次 |
| 实现第 5 步的补偿任务后，模拟提交后未发消息 | 补偿扫描在到期后处理订单 |

先核对消费日志和数据库变化，再开启补偿扫描做最后一项，避免把扫描结果误认为 MQ 消费成功。

官方参考：[经典延迟等级](https://rocketmq.apache.org/zh/docs/4.x/producer/04message3/) · [Push 消费与重试](https://rocketmq.apache.org/zh/docs/4.x/consumer/02push/)
