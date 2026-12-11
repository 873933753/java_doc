# Spring 中如何在每次请求时获取新的 TestService 实例

`@RestController` 默认是单例。如果把一个普通的 `@Scope("prototype")` Bean 直接注入控制器字段，Spring 会在创建控制器时为该字段获取一次实例。后续请求复用同一个控制器，也会复用字段里保存的实例。

如果希望每次进入接口方法都能使用新的 `TestService`，可以使用 `ObjectFactory` 按需获取实例，也可以使用作用域代理。两种方式的区别在于**什么时候获取新实例**。

下面是两个独立示例。切换方案时，需要同步修改 `TestService` 上的 `@Scope` 配置。

## 方案 2：使用 ObjectFactory 按需获取实例

将 `TestService` 声明为普通的 prototype Bean，在控制器中注入 `ObjectFactory<TestService>`。**每调用一次 `getObject()`，Spring 就创建一个新的 `TestService` 实例。**

### TestService.java

```java
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

@Component
@Scope("prototype")
public class TestService {

    private String name = "hanber";

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
```

### TestController.java

```java
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/test")
public class TestController {

    private final ObjectFactory<TestService> testFactory;

    public TestController(ObjectFactory<TestService> testFactory) {
        this.testFactory = testFactory;
    }

    @GetMapping("/factory")
    public String getDetailFactory() {
        TestService service = testFactory.getObject();

        service.setName("Tom");
        return service.getName(); // 返回 "Tom"
    }
}
```

每次访问 `/test/factory`，方法开头都会执行一次 `getObject()`。本次请求中的 `setName()` 和 `getName()` 都通过同一个局部变量 `service` 调用，因此可以读到刚写入的值。下次请求会重新执行 `getObject()`，得到另一个实例。

如果想验证每次 `getObject()` 是否都返回新实例，可以在方法内直接用 `==` 比较引用：

```java
TestService first = testFactory.getObject();
TestService second = testFactory.getObject();

System.out.println(first == second); // false
```

## 方案 3：使用 ScopedProxyMode.TARGET_CLASS 注入代理

给 prototype Bean 开启作用域代理后，控制器字段持有的是一个稳定的代理引用。**每次通过代理调用可代理的业务方法时，代理都会获取一个新的目标实例，并把这次调用转发给它。**

### TestService.java

这里给每个实例分配一个 ID，方便观察方法调用落在哪个目标实例上。

```java
import java.util.UUID;
import org.springframework.context.annotation.Scope;
import org.springframework.context.annotation.ScopedProxyMode;
import org.springframework.stereotype.Component;

@Component
@Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS)
public class TestService {

    private final UUID instanceId = UUID.randomUUID();
    private String name = "hanber";

    public UUID getInstanceId() {
        return instanceId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
```

### TestController.java

```java
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/test")
public class TestController {

    private final TestService testProxy;

    public TestController(TestService testProxy) {
        this.testProxy = testProxy;
    }

    @GetMapping("/proxy")
    public String getDetailProxy() {
        System.out.println(testProxy.getInstanceId()); // 目标实例 A 的 ID
        System.out.println(testProxy.getInstanceId()); // 目标实例 B 的 ID

        testProxy.setName("Tom");   // 写入目标实例 C
        return testProxy.getName(); // 读取目标实例 D，返回初始值 "hanber"
    }
}
```

访问一次 `/test/proxy`，日志中会打印两个不同的实例 ID，接口返回 `hanber`。虽然四次调用都使用同一个 `testProxy` 字段，但每次调用都由一个新的目标实例执行。

## 两种方案怎么选

| 对比项 | `ObjectFactory` + 普通 prototype Bean | prototype Bean + 作用域代理 |
| --- | --- | --- |
| 控制器中注入什么 | `ObjectFactory<TestService>` | `TestService` 代理 |
| 什么时候获取新实例 | 每次调用 `getObject()` 时 | 每次通过代理调用可代理的业务方法时 |
| 一次请求内如何处理状态 | 将实例保存在局部变量中，多次调用可以共享状态 | 连续两次代理调用分别使用不同的目标实例 |
| 适用场景 | 每次进入接口获取一个新实例，并在本次处理中复用 | 每个方法调用独立完成工作 |

**对于“每次进入 `getDetail()` 都获取一个新的 `TestService`，并在本次处理中一直使用它”这个需求，选方案 2。** 将 `TestService` 配置为 `@Scope("prototype")`，然后在方法开头调用一次 `testFactory.getObject()` 即可。如果保留方案 3 的 `proxyMode` 配置，`getObject()` 获取的仍然是作用域代理。


===========================================================


======================

## Spring 中 `ObjectProvider` 和 `ObjectFactory` 有什么区别？

`ObjectProvider<T>` 继承自 `ObjectFactory<T>`。两者都可以按需获取 Bean。`ObjectFactory` 只提供无参的 `getObject()`，`ObjectProvider` 还支持传入构造参数、获取可选 Bean 和遍历多个候选 Bean。[ObjectFactory 官方文档](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/beans/factory/ObjectFactory.html) · [ObjectProvider 官方文档](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/beans/factory/ObjectProvider.html)

| 需求 | `ObjectFactory<T>` | `ObjectProvider<T>` |
| --- | --- | --- |
| 按需获取一个 Bean | `getObject()` | `getObject()` |
| 创建 Bean 时传入本次调用的参数 | 不支持传参 | `getObject(args...)` |
| 没有匹配的 Bean 时返回 `null` | 无对应方法 | `getIfAvailable()` |
| 没有匹配项或无法确定唯一候选时返回 `null` | 无对应方法 | `getIfUnique()` |
| 遍历所有匹配的 Bean | 无对应方法 | `forEach(...)`、`stream()` |

### 为什么 `CouponChecker` 用 `ObjectProvider`？

前面两个例子的区别在于，**调用方是否需要在获取 Bean 时传参**。

```java
// TestService：获取时无需传参，ObjectFactory 就够用
@Autowired
private ObjectFactory<TestService> testFactory;

// CouponChecker：获取时要传入本次订单的两条优惠券记录
@Autowired
private ObjectProvider<CouponChecker> checkerProvider;
```

在 `OrderService` 查到 `coupon` 和 `userCoupon` 后：

```java
CouponChecker checker = checkerProvider.getObject(coupon, userCoupon);
checker.isOk();
```

`coupon` 和 `userCoupon` 对应构造方法 `CouponChecker(Coupon coupon, UserCoupon userCoupon)` 的两个参数。如果把字段声明为 `ObjectFactory<CouponChecker>`，调用 `getObject(coupon, userCoupon)` 就会编译失败，因为这个接口只声明了无参方法。

**是否每次得到新对象，由目标 Bean 的作用域决定。** 在这个例子里，`ObjectProvider` 负责把本次订单的参数传进去，`@Scope("prototype")` 负责让 Spring 每次创建新的 `CouponChecker`。对于默认的单例 Bean，反复调用两个接口的无参 `getObject()`，得到的都是同一个实例。