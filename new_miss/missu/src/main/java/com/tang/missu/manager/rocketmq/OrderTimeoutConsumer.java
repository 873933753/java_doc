package com.tang.missu.manager.rocketmq;

import com.tang.missu.bo.OrderMessageBO;
import com.tang.missu.service.OrderCancelService;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.client.exception.MQClientException;
import org.apache.rocketmq.common.message.MessageExt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Configuration
@ConditionalOnProperty(
        prefix = "rocketmq",    // 配置前缀
        name = "enabled",       // 与前缀组合成配置项 rocketmq.enabled
        havingValue = "true",   // 仅当配置值为 true 时注册该 Bean
        matchIfMissing = false  // 未配置开关时不注册该 Bean
)
public class OrderTimeoutConsumer implements MessageListenerConcurrently {
    private final OrderCancelService orderCancelService;

    public OrderTimeoutConsumer(OrderCancelService orderCancelService) {
        this.orderCancelService = orderCancelService;
    }

    // @Bean - 告诉 Spring，将这个方法返回的对象加入 Spring 容器管理。
    // initMethod = "start" - 当这个 Bean 完成初始化准备工作时，自动调用它的 start() 方法
    // 当 Spring 容器关闭时，自动执行 consumer.shutdown();
    // 原来需要自己写的 consumer.start()，现在交给 Spring 自动调用了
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
        // 将当前对象注册为消息监听器
        consumer.registerMessageListener(this);
        return consumer;
    }


    // RocketMQ收到消息后自动回调该方法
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
