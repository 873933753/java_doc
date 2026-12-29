package com.tang.missu.api.v1;

import com.tang.missu.manager.rocketmq.ProducerSchedule;
import com.tang.missu.service.TestService;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;


/* 测试注入的对象是单例的 */
@RestController
@RequestMapping("/test")
public class TestController {
    @Autowired
    private TestService testService;

    @Autowired
    private TestService testService2;

    @GetMapping("")
    public void getDetail(){
        // 打印对象看编码 - 打印的编码相同，说明访问的是同一个对象，但是不能说明springboot默认注入的对象是单例的
        // 连续打印都是同一个对象 - com.tang.missu.service.TestService@620e067f

        // TestService上加上了@Scope，还是连续打印同一个对象 - 连续打印同一个对象并不能说明是单例还是多例的
        // 原因：sp是在Spring 只在创建 TestController 这个对象的时候，给它的 testService 字段赋值一次。之后这个 TestController 对象一直活着，字段也就一直是第一次赋的那个对象。
        System.out.println("1"+this.testService);
        System.out.println("2"+this.testService2);
    }

    // 想要的是每次访问 getDetail ，testService就是一个新的对象

    // 方案1:注入但参数 - 不推荐，麻烦
    @GetMapping("/test1")
    public void getDetail(@Autowired TestService test){
        System.out.println(test);
    }

    // 方案2:ObjectFactory/Provider	通过工厂对象按需获取
    @Autowired
    private ObjectFactory<TestService> testFactory;

    @GetMapping("/factory")
    public void getDetailFactory(){
        System.out.println(this.testFactory.getObject());
    }

    // 方案3:动态代理 - @Scope(value = "prototype", proxyMode = ScopedProxyMode.TARGET_CLASS) 注入代理，调用时转发到新实例
    @Autowired
    private TestService testProxy;

    @GetMapping("/proxy")
    public void getDetailProxy(){
        System.out.println(this.testProxy);
    }



    @Autowired
    private ObjectProvider<ProducerSchedule> producerScheduleProvider;

    @Value("${rocketmq.topic:}")
    private String topic;

    /* 测试生产者的消息能否加入到消息队列中 */
    /**
     * 测试调用这个方法生产一个消息
     */
    @GetMapping("/push")
    public String pushMessageToMQ(){
        ProducerSchedule producerSchedule = producerScheduleProvider.getIfAvailable();
        if (producerSchedule == null) {
            return "RocketMQ 未开启";
        }
        try {
            producerSchedule.send(topic, "testOrderId");
            return "消息发送成功";
        } catch (Exception e) {
            e.printStackTrace();
            return "消息发送失败";
        }
    }
}
