package com.tang.missu.manager.redis;

import com.tang.missu.bo.OrderMessageBO;
import com.tang.missu.service.CouponBackServie;
import com.tang.missu.service.OrderCancelService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

// 收到订阅的消息
//@Component
public class TopicMessageListenner implements MessageListener {

    @Autowired
    private OrderCancelService orderCancelService;

    @Autowired
    private CouponBackServie couponBackServie;

    @Override
    public void onMessage(Message message, @Nullable byte[] bytes) {
        byte[] body = message.getBody();
        byte[] channel = message.getChannel();

        String expiredKey = new String(body);
        String topic = new String(channel);
//        System.out.println(expiredKey);
//        System.out.println(topic);

        // 归还库存操作 - 放在同一个事务中
        OrderMessageBO messageBO = new OrderMessageBO(expiredKey);
        orderCancelService.cancel(messageBO);

        // 归还优惠券
//        couponBackServie.returnBack(messageBO);

    }
}
