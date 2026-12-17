package com.tang.missu.service;

import com.tang.missu.bo.OrderMessageBO;
import com.tang.missu.core.enumeration.OrderStatus;
import com.tang.missu.exception.http.ServerErrorException;
import com.tang.missu.model.Order;
import com.tang.missu.respoitory.OrderRepository;
import com.tang.missu.respoitory.UserCouponRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class CouponBackServie {
    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private UserCouponRepository userCouponRepository;

    @Transactional
    public void returnBack(OrderMessageBO bo) {
        Long couponId = bo.getCouponId();
        Long uid = bo.getUserId();
        Long orderId = bo.getOrderId();

        // 没有使用优惠券不用归还
        if (couponId == -1) {
            return;
        }

        Optional<Order> optional = orderRepository.findFirstByUserIdAndId(uid, orderId);
        // 订单不存在
        Order order = optional.orElseThrow(() ->new ServerErrorException(9999));

        // 只有用户待支付和取消才归还优惠券
        if (order.getStatusEnum().equals(OrderStatus.UNPAID)
                || order.getStatusEnum().equals(OrderStatus.CANCELED)) {
            this.userCouponRepository.returnBack(couponId, uid,orderId);
        }
    }
}
