package com.tang.missu.manager.rocketmq;

import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;

/**
 * 如果要在构造函数里实例化一个对象的话, 可能读取不到配置文件里的值
 * 此时@Value可能为空值
 *
 * 之前用@Autowired注入的时候, A,B都需要加入容器, A又依赖于B
 * 如果要把B注入进A中, 就要求A必须先实例化完成, 类似@Value也是如此
 *
 * 之前给一个静态成员变量注入一个对象时, 当时使用了Setter
 *
 *
 * SpringBoot考虑过这个问题, 使用@PostConstruct
 *
 * 总结: 如果你想在实例化时做一些事情, 尤其是需要依赖注入的东西@Value@Autowired的东西时
 * 最好写一个自定义方法加上@PostConstruct
 *
 * 顺序:
 * A的Constructor -》 @Autowired/@Value B -》@PostConstruct
 */
@Component
@ConditionalOnProperty(
        prefix = "rocketmq",    // 配置前缀
        name = "enabled",       // 与前缀组合成配置项 rocketmq.enabled
        havingValue = "true",   // 仅当配置值为 true 时注册该 Bean
        matchIfMissing = false  // 未配置开关时不注册该 Bean
)
public class ProducerSchedule {
    private DefaultMQProducer producer;

    @Value("${rocketmq.producer.group}")
    private String producerGroup;

    @Value("${rocketmq.name-addr}")
    private String namesrvAddr;

    @Value("${rocketmq.timeoutTopic}")
    private String timeoutTopic;

    @Value("${rocketmq.timeoutTag}")
    private String timeoutTag;

    // 计算 pay-time-limit 对应的延迟消息等级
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
                        "仅支持 30 或 3600 秒，当前值为 " + seconds);
        }
    }



    public ProducerSchedule() {
        // 容器实例化这个对象时, 肯定会调用构造函数
        //构造函数中无法取得@Value的值, 因此把这个逻辑放在外面
        //this.producer = new DefaultMQProducer(this.producerGroup);
        //this.producer.setNamesrvAddr(this.namesrvAddr);
    }

    // springboot启动的时候就会执行
    /**
     * SpringBoot提供@PostConstruct来应对这种方法
     * SpringBoot会在构造函数之后执行这个方法
     */
    @PostConstruct
    public void defaultMQProducer(){
        if(this.producer == null){
            this.producer = new DefaultMQProducer(this.producerGroup);
            this.producer.setNamesrvAddr(this.namesrvAddr);
        }
        try{
            // 生成者启动成功
            this.producer.start();
            System.out.println("RocketMQ的生产者已启动.");


        } catch (MQClientException e) {
            e.printStackTrace();
        }
    }

    // 生产者发送消息
    // 主题，消息内容
    // 接口测试使用
    public String send(String topic, String messageText) throws Exception {
        // 转为byte数组
        Message message = new Message(topic, messageText.getBytes());
        // 还需要设置一个延时级别(1s,5s,10s,30s,1m,2m,3m,4m,5m,6m,7m,8m,9m,10m,20m,30m,1h..)
        message.setDelayTimeLevel(4); //30s
        // 发送到队列, 有一个结果类可以接受结果
        SendResult result = producer.send(message);

        // 抛出异常，避免后续使用未成功启动的生产者
        if (result.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException(
                    "RocketMQ 消息发送状态异常：" + result.getSendStatus()
            );
        }

        System.out.println("RocketMQ生产者已发送信息, ID: " + result.getMsgId());
        return result.getMsgId();
    }


    // 生产者发送订单延迟消息
    // 订单延时支付取消逻辑
    public void sendOrderTimeout(Long uid,Long oid,Long couponId) throws Exception {
        String key = oid.toString();
        String body = uid + "," + oid + "," + couponId;
        Message message = new Message(
                timeoutTopic, // 主题
                timeoutTag, // 供消费者按标签筛选消息
                key, // 用订单 ID 查询和追踪消息
                body.getBytes(StandardCharsets.UTF_8) //消息内容，指定格式，避免乱码
        );

        message.setDelayTimeLevel(timeoutLevel); // 17 - 对应60分钟

        SendResult result = producer.send(message);

        if (result.getSendStatus() != SendStatus.SEND_OK) {
            throw new IllegalStateException("订单超时消息发送失败");
        }
    }
}
