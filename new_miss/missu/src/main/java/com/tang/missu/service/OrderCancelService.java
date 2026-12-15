package com.tang.missu.service;

import com.tang.missu.bo.OrderMessageBO;
import com.tang.missu.exception.http.ServerErrorException;
import com.tang.missu.model.Order;
import com.tang.missu.respoitory.OrderRepository;
import com.tang.missu.respoitory.SkuRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

// 如果收到多次消息，这里的判断逻辑是有问题的。接收一次是没问题的。
@Service
public class OrderCancelService {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SkuRepository skuRepository;


//    @EventListener // 这里可用发布订阅的模式
    @Transactional // 事务
    public void cancel(OrderMessageBO messageBO){
        // orderid 小于0抛出异常
        if (messageBO.getOrderId() <= 0){
            // 这里应该抛出一个Custom异常，不是返回给前端的http异常，先暂时用9999代替
            throw new ServerErrorException(9999);
        }
    }

    private void cancel(Long oid){
        Optional<Order> orderOptional = orderRepository.findById(oid);
        // order不存在
        Order order= orderOptional.orElseThrow(() -> new ServerErrorException(9999));
        // 将订单状态改为 已取消 - 支付时间已过期
        int res = orderRepository.cancelOrder(oid);
        // 状态修改失败则不回复库存
        if (res != 1){
            return;
        }
        order.getSnapItems().forEach(i -> {
            // 循环一个个恢复sku的库存 - 库存是在sku表而不是order表
            skuRepository.recoverStock(i.getSpuId(),i.getCount().longValue());
        });
    }
}
