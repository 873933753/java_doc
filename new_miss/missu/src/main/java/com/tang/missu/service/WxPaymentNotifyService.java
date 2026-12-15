package com.tang.missu.service;

import com.tang.missu.core.enumeration.OrderStatus;
import com.tang.missu.core.wxConfig.WxPayProperties;
import com.tang.missu.exception.http.ServerErrorException;
import com.tang.missu.model.Order;
import com.tang.missu.respoitory.OrderRepository;
import com.wechat.pay.java.service.payments.model.Transaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class WxPaymentNotifyService {

    // 微信支付配置参数
    @Autowired
    private WxPayProperties wxPayProperties;

    // 订单数据库操作
    @Autowired
    private OrderRepository orderRepository;


    /**
     * 处理微信支付异步通知
     *
     * 1. 验证微信支付通知签名。
     * 2. 解密微信支付通知数据。
     * 3. 校验交易信息。
     * 4. 更新本地订单状态。
     *
     * @param Transaction
     */
    @Transactional // 事务
    public void processPayNotify(Transaction transaction) {

        // 1. 校验微信支付交易信息
        this.checkTransaction(transaction);

        // 2. 处理本地订单业务
        this.deal(transaction);
    }

    /**
     * 校验微信支付返回的交易信息
     */
    private void checkTransaction(Transaction transaction) {

        // 校验支付状态
        if (transaction.getTradeState()
                != Transaction.TradeStateEnum.SUCCESS) {

            throw new ServerErrorException(50018);
        }

        // 校验商户号
        if (!wxPayProperties.getMerchantId()
                .equals(transaction.getMchid())) {

            throw new ServerErrorException(50019);
        }

        // 校验小程序AppID
        if (!wxPayProperties.getAppId()
                .equals(transaction.getAppid())) {

            throw new ServerErrorException(50020);
        }

        // 校验商户订单号
        String orderNo = transaction.getOutTradeNo();

        if (orderNo == null || orderNo.trim().isEmpty()) {
            throw new ServerErrorException(50021);
        }

        // 校验微信支付交易流水号
        String transactionId = transaction.getTransactionId();

        if (transactionId == null || transactionId.trim().isEmpty()) {
            throw new ServerErrorException(50023);
        }
    }

    /*
    *   // 1. 查询本地订单并加锁

        // 2. 校验支付金额和币种

        // 3. 支付幂等性判断

        // 4. 更新订单状态

        // 5. 保存微信支付交易流水号
    * */
    // 接收到微信回调后需要处理我们的系统里的逻辑
    // 1 - 修改订单状态 unpaid -> paid (下单的时候已经预扣除了库存，这里不用重复扣除)
    private void deal(Transaction transaction) {
        String orderNo = transaction.getOutTradeNo();
        Optional<Order> orderOptional = this.orderRepository.findFirstByOrderNo(orderNo);
        Order order = orderOptional.orElseThrow(() -> new ServerErrorException(50009));

        // 更新订单状态
        int res = -1; // 受影响的结果的条数
        // 如果订单状态是upaid的才改为paid
        // 如果订单是CANCELED状态为何也能改为paid，这里是极限情况，
        // 例如订单的过期支付时间为18:23:59，用户在18:23:58付款，然后等待支付回调的过程中，延迟消息队列将订单状态改为已取消，就导致此时的订单状态是已取消
        // 所以订单状态无论是upaid还是canceled，只要微信通知支付成功了就可以改订单的状态
        if (order.getStatus().equals(OrderStatus.UNPAID.value())
                || order.getStatus().equals(OrderStatus.CANCELED.value())) {
            res = this.orderRepository.updateStatusByOrderNo(orderNo, OrderStatus.PAID.value());
        }
        // 如果更新不成功
        if (res != 1) {
            throw new ServerErrorException(50029);
        }
    }
}
