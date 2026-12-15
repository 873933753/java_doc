package com.tang.missu.manager.redis;


import com.tang.missu.bo.OrderMessageBO;
import com.tang.missu.service.CouponBackServie;
import com.tang.missu.service.OrderCancelService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.lang.Nullable;

public class TopicMessageListenerP implements MessageListener {
    /**
     * 这里还有一种写法
     * TopListener使用publish()仅在app中发布消息
     * 在OrderService中使用@EventListener来接受发布的信息
     */

    private static ApplicationEventPublisher publisher;

    @Autowired
    public void setPublisher(ApplicationEventPublisher publisher){
        TopicMessageListenerP.publisher = publisher;
    }

    @Override
    public void onMessage(Message message, @Nullable byte[] bytes) {
        byte[] body = message.getBody();
        byte[] channel = message.getChannel();

        String expiredKey = new String(body);
        String topic = new String(channel);
//        System.out.println(expiredKey);
//        System.out.println(topic);

        //
        OrderMessageBO messageBO = new OrderMessageBO(expiredKey);
        TopicMessageListenerP.publisher.publishEvent(messageBO);

    }
}
