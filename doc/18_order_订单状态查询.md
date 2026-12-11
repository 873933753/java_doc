# 订单状态查询
- 按照状态OrderStatus查询订单

## 已取消
- 取消状态的改变方式有3种
1. 用户主动取消
2. 客服取消 - CMS中
3. 订单延迟未支付主动取消
> 轮询-不推荐；这里采取 **延迟消息队列**触发订单状态的改变，问题：延迟消息队列失败如何处理？ - 可以根据订单的createTime去做判断



## canceled和Unpaid
- 这两个状态比较难处理，给出两个方案有各自的好处

> 订单有CreateTime，延迟支付时间Pay-Time-Limit=3600s  => 可以计算出订单支付有效期的结束时间 EndTime

1. 下单时就将EndTime固化写到Order表中（数据库中的expired_time字段）
后续比对now 和 endTime

2. 下单时不写入endTime，去实时比对endTime
每次根据creatTime和Pay-Time-Limit计算


### 在Order表新增expired_time字段
1. 给订单表加列
```sql
USE `missu`;

ALTER TABLE `order`
    ADD COLUMN `expired_time` DATETIME(3) NULL DEFAULT NULL
    COMMENT '订单支付过期时间';

SHOW COLUMNS FROM `order` LIKE 'expired_time';
```

2. 更新 Order 实体
```java
@Column(name = "expired_time")
private Date expiredTime;
```

> 两种方式的区别：如果配置的Pay-Time-Limit永远不变，两种方式没有区别
> 如果以前Pay-Time-Limit之前设置小时，后续设置半小时，那以前的订单也会按照半小时算


### 法1:下订单写入expired_time
1. 配置文件配置延迟支付时间

2. 计算expiredTime并写入订单中
```java
Calendar now = Calendar.getInstance();
        Date expiredTime = CommonUtil.addSomeSeconds(now,payTimeLimit).getTime();
```

> 此处有一个问题，目前的createTime是数据库创建的，now是代码中，两个时间是否相等？需要统一（否则会导致expired_time计算得不够精确）

- 解决方法：就是订单创建的时候给createTime赋值不用数据库的
注意：buider不能给基类的变量赋值，要用set（这里用新增的placed_time当做createTime）
```
```

`下单测试：crateTime和placedTime还是有误差的`
![crateTime和placedTime还是有误差的](./assets/18/placed_time.png)



## 接口：查询未支付订单

## 接口：查询其他状态的订单 - 除了canceled和unpaid

## 接口：查询订单详情
