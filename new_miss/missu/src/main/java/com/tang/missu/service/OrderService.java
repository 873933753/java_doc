package com.tang.missu.service;

import com.tang.missu.core.LocalUser;
import com.tang.missu.core.enumeration.OrderStatus;
import com.tang.missu.dto.OrderDTO;
import com.tang.missu.dto.SkuInfoDTO;
import com.tang.missu.exception.http.ForbiddenException;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.logic.CouponChecker;
import com.tang.missu.logic.OrderChecker;
import com.tang.missu.manager.rocketmq.ProducerSchedule;
import com.tang.missu.model.*;
import com.tang.missu.respoitory.CouponRepository;
import com.tang.missu.respoitory.OrderRepository;
import com.tang.missu.respoitory.SkuRepository;
import com.tang.missu.respoitory.UserCouponRepository;
import com.tang.missu.utils.CommonUtil;
import com.tang.missu.utils.OrderUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
public class OrderService {

    @Autowired
    private SkuService skuService;

    @Autowired
    private CouponRepository couponRepository;

    @Autowired
    private UserCouponRepository userCouponRepository;

    @Autowired
    private ObjectProvider<CouponChecker> couponCheckerProvider;

    @Value("${missu.order.max-sku-limit}") // 从配置文件读
    private int maxSkuLimit;

    @Value("${missu.order.pay-time-limit}")
    private int payTimeLimit;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private SkuRepository skuRepository;

    // redis
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /*提交订单 - 订单校验逻辑*/
    public OrderChecker isOk(Long uid, OrderDTO orderDTO){
        // 1.校验 finalTotalPrice 非负
        if (orderDTO.getFinalTotalPrice().compareTo(new BigDecimal("0")) <= 0){
            throw new ParameterException(50011);
        }

        // 2. 校验sku
        // 提取 ID - 将skuList 转为stream流 提取为 skuIdList
        List<Long> skuIdList = orderDTO.getSkuInfoList()
                .stream()
                .map(SkuInfoDTO::getId)
                .collect(Collectors.toList());

        // 按 ID 批量查库 - 拿skuIdList去数据库查sku的真实信息
        List<Sku> skuList = skuService.getSkuListByIds(skuIdList);


        // 3.优惠券校验
        // 有优惠券才需要校验，没有则吧需要
        Long couponId = orderDTO.getCouponId();
        CouponChecker couponChecker = null;
        if(couponId != null){ // 有优惠券才校验
            // 查库 - 查coupon和userCoupon
            // coupon为空 - 说明优惠券不存在
            Coupon coupon = couponRepository.findById(couponId)
                    .orElseThrow(() -> new ParameterException(40004));

            // userCoupon为空 - 说明用户未领取优惠券，没有这个优惠券
            UserCoupon userCoupon = userCouponRepository.findFirstByUserIdAndCouponIdAndStatus(uid,couponId,1)
                    .orElseThrow(() -> new ParameterException(50006));

            // 剩下的优惠券校验逻辑放在CouponChecker中
//            couponChecker = new CouponChecker(coupon,userCoupon);

            // 获取实例。每次执行这一行，Spring 都会用本次传入的两条记录创建新的 CouponChecker，并为它注入 IMoneyDiscount
            couponChecker = couponCheckerProvider.getObject(coupon);
        }
        OrderChecker orderChecker = new OrderChecker(orderDTO,skuList,couponChecker,this.maxSkuLimit);

        // 返回数据
        orderChecker.isOK();
        return orderChecker;
    }


    /* 下单逻辑 - 将订单的数据插入到数据库中*/
    /*1. 数据组装
    * 2. 将数据插入到数据库
    * 减库存 - 预扣除，下单成功就扣除（不是支付成功）
    * 核销优惠券
    * 加入到延迟消息队列（库存归还，优惠券归还）
    * 返回前端订单id
    *
    * */

    /* 为什么这里要加上事务注解？
    * 1。因为placeOrder里有连续的更新数据库的操作，这里需要保证整个操作的连续性，任何一次操作失败需要回滚
    * （比如，placeOrder执行到库存扣减，还未优惠券核销，此时服务器宕机。只要任何一个数据库操作失败了，所有操作需要回滚）
    * */
//    但是这里存在一个问题。

//    @Transactional 管理的是数据库事务，普通 RocketMQ 消息发送并不受这个数据库事务控制。
    @Transactional //加上事务来确保原子性
    public Long placeOrder(Long uid,OrderDTO orderDTO,OrderChecker orderChecker){
        String OrderNo = OrderUtil.makeOrderNo();
        // 日历类
        // new Date() 回答的是 “是什么时间？” ，而 Calendar.getInstance() 让你能回答 “在这个时间基础上，我想怎么改？”
        Calendar now = Calendar.getInstance();
        Calendar now1 = (Calendar) now.clone();// 拷贝now，因为调用add，now后续变成了expiredTime，placedTime要用now1
        Date expiredTime = CommonUtil.addSomeSeconds(now,payTimeLimit).getTime();

        // 要插入的order数据
        Order order = Order.builder()
                .orderNo(OrderNo)
                .totalPrice(orderDTO.getTotalPrice()) // 前端传的数据不可信，但是这里已经校验过了
                .finalTotalPrice(orderDTO.getFinalTotalPrice())
                .userId(uid)
                .totalCount(orderChecker.getTotalCount().longValue()) // 转为整型
                .snapImg(orderChecker.getLeaderImg())
                .snapTitle(orderChecker.getLeaderTitle())
                .status(OrderStatus.UNPAID.value())//订单状态-枚举,待支付
                .expiredTime(expiredTime)
                .placedTime(now1.getTime())
                .build();
        // address和SnapItems是json字符串类型 -单独赋值
        order.setSnapAddress(orderDTO.getAddress());
        order.setSnapItems(orderChecker.getOrderSkuList());
        // 给订单赋createTime而不是数据库生成,builder不能给基类的变量赋值
//        order.setCreateTime(now1.getTime());

        // 写入数据库中
        orderRepository.save(order);

        // 库存扣减
        this.reduceStock(orderChecker);

        // 优惠券核销 - 使用了优惠券才核销，否则不用核销
        Long couponId = -1L; //默认优惠券id为-1，没有则不用核销，保证redis key的一致性
        if (orderDTO.getCouponId() != null){
            this.writeOffCoupon(orderDTO.getCouponId(),order.getId(),uid);
            couponId = orderDTO.getCouponId();
        }

        // 写入redis
//        this.sendToRedis(uid,order.getId(),couponId);

        // 写入延迟消息队列
        this.sendToRocketMQ(uid, order.getId(), couponId);

        // 将订单id返回给前端
        return order.getId(); // 也可以用orderNo 但是字符串的查询没有自增的属性快的
    }


    /*订单查询*/
    public Page<Order> getUnpaid(Integer page, Integer size){
        Pageable pageable = PageRequest.of(page,size, Sort.by("createTime").descending());
        Long uid = LocalUser.getUser().getId();
        Date now = new Date();
        return this.orderRepository.findByExpiredTimeGreaterThanAndStatusAndUserId(now,OrderStatus.UNPAID.value(), uid,pageable);
    }

    public Page<Order> getByStatus(Integer status,Integer page,Integer size) {
        Pageable pageable = PageRequest.of(page,size, Sort.by("createTime").descending());
        Long uid = LocalUser.getUser().getId();
        if(status == OrderStatus.All.value()){
            return this.orderRepository.findByUserId(uid,pageable);
        }
        return this.orderRepository.findByUserIdAndStatus(uid, status, pageable);
    }

    /* 订单详情 */
    public Optional<Order> getOrderDetail(Long oid){
        Long uid = LocalUser.getUser().getId();
        return this.orderRepository.findFirstByUserIdAndId(uid, oid);
    }


    /* 库存扣减 */
    public void reduceStock(OrderChecker orderChecker){
        // 获取订单的skuList 然后单个sku扣减库存
        List<OrderSku> orderSkuList = orderChecker.getOrderSkuList();
        for (OrderSku orderSku : orderSkuList){
            // 扣减单个sku的库存
            // result - 是数据库更新影响的条数，如果是1更新成功
            int result = this.skuRepository.reduceStock(orderSku.getId(),orderSku.getCount().longValue());
            // 更新不成功
            if (result != 1){
                throw new ParameterException(50003);
            }
        }
    }


    /* 优惠券核销
     * @param couponId -优惠券id
     * @param oid - 订单id
     * @param uid 用户id
     */
    private void writeOffCoupon(Long couponId, Long oid, Long uid){
        int result = this.userCouponRepository.writeOff(couponId,oid,uid);
        // 优惠券核销失败
        if (result != 1){
            throw new ForbiddenException(40012);
        }
    }


    // 将订单优惠券信息存入redis中 - 用于归还库存和优惠券
    // 用户id，订单id，优惠券id
    private void sendToRedis(Long uid,Long oid,Long couponId){
        String key = uid.toString()+","+oid.toString()+","+couponId.toString();
        // 需要用try catch包裹，因为redis有可能宕机，并不是一定会写入成功的
        // key ,value-随意设置主要是key，过期时间，时间单位
        try {
            stringRedisTemplate.opsForValue().set(key,"1",this.payTimeLimit, TimeUnit.SECONDS);
        }catch (Exception e){
            // 这里不要抛出异常，因为placeOrder上架了事务，否则会以为redis问题导致用户不能正常下单，需要保证下单流程
            e.printStackTrace();
        }
    }


    @Autowired
    private ObjectProvider<ProducerSchedule> producerScheduleProvider;

    private void sendToRocketMQ(Long uid, Long oid, Long couponId) {
        ProducerSchedule producerSchedule = producerScheduleProvider.getIfAvailable();
        if (producerSchedule == null) {
            log.info("RocketMQ 未开启，跳过订单超时消息，订单 {}", oid);
            return;
        }

        // 此时仍在下单事务中，只注册回调
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronizationAdapter() {
                    @Override
                    public void afterCommit() {
                        // 执行到这里时，订单已经提交
                        try {
                            producerSchedule.sendOrderTimeout(uid, oid, couponId);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            log.error("发送超时消息被中断，订单 {}", oid, e);
                        } catch (Exception e) {
                            log.error("超时消息发送失败，等待补偿，订单 {}", oid, e);
                        }
                    }
                });
    }


}
