package com.tang.missu.manager.rocketmq;

import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.common.message.Message;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(
        prefix = "rocketmq",    // 配置前缀
        name = "enabled",       // 与前缀组合成配置项 rocketmq.enabled
        havingValue = "true",   // 仅当配置值为 true 时注册该 Bean
        matchIfMissing = false  // 未配置开关时不注册该 Bean
)
public class ConsumerSchedule implements CommandLineRunner {
    @Value("${rocketmq.consumer.consumer-group}")
    private String consumerGroup;

    @Value("${rocketmq.topic}")
    private String topic;

    @Value("${rocketmq.name-addr}")
    private String namesrvAddr;


    public void messageListener() throws MQClientException {
        DefaultMQPushConsumer consumer = new DefaultMQPushConsumer(consumerGroup);
        consumer.setNamesrvAddr(namesrvAddr);
        // 主题要和生产者的一直才能接收到
        consumer.subscribe(topic,"*");//监听所有消息
        consumer.setConsumeMessageBatchMaxSize(1);//每次消费几条消息

        /*
            注册监听器 参数是 MessageListenerConcurrently 是一个接口, 如何获取这个对象?
            类似于回调函数的写法, 参数是回调的结果,
            也可以写成匿名类那种, new MessageListenerConcurrently(){@Override}
            Byte[]转String
         */
        // registerMessageListener() 负责告诉 RocketMQ 收到消息后应该执行什么代码。
        consumer.registerMessageListener((MessageListenerConcurrently) (messages, context) -> {
            for(Message message : messages){
                System.out.println("RocketMQ消费者接受到消息: "+ new String(message.getBody()));
            }
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        });

        // start() 负责启动消费者。
        consumer.start();
        System.out.println("RocketMQ的消费者已启动.");

    }

    /**
     * 优点: 这个方法能确保只执行一次, 多用于程序启动时初始化资源
     * 可以替代@PostConstruct
     * @param args
     * @throws Exception
     */
    // run() 只负责在应用启动时执行一次初始化工作。
    @Override
    public void run(String... args) throws Exception {
        this.messageListener();
    }
}
