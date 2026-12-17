package com.tang.missu.respoitory;

import com.tang.missu.model.Order;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order,Long> {
    /**
     * 查询unpaid订单
     * status = unpaid && expiredTime > now
     * uid
     */
    Page<Order> findByExpiredTimeGreaterThanAndStatusAndUserId(Date now, Integer status, Long uid, Pageable pageable);

    // 查询所有的订单
    Page<Order> findByUserId(Long uid, Pageable pageable);
    // 其他状态 - 不能用于查unpaid和cancel的订单
    Page<Order> findByUserIdAndStatus(Long uid, Integer status, Pageable pageable);

    // 查订单详情
    Optional<Order> findFirstByUserIdAndId(Long uid, Long oid);


    // 根据订单号查订单 - 用于微信回调查订单
    Optional<Order> findFirstByOrderNo(String orderNo);

    // 更新订单状态 - 通用的改订单
    @Modifying
    @Query("update Order o set o.status=:status where o.orderNo=:orderNo")
    int updateStatusByOrderNo(String orderNo, Integer status);

    /**
     * 更新订单的微信预支付ID
     *
     * 只有订单仍处于待支付状态且未过期时，
     * 才允许保存微信支付返回的 prepayId。
     *
     * @return 更新的记录数
     */
    @Transactional
    @Modifying
    @Query(value = "UPDATE `order` " +
            "SET prepay_id = :prepayId " +
            "WHERE id = :orderId " +
            "AND user_id = :userId " +
            "AND status = :status " +
            "AND expired_time > NOW()",
            nativeQuery = true)
    int updatePrepayId(@Param("orderId") Long orderId,
                       @Param("userId") Long userId,
                       @Param("prepayId") String prepayId,
                       @Param("status") Integer status);

    // 将订单状态改为 已取消
    // 订单状态只有为1未支付才可以改为取消
    // o.expiredTime <= CURRENT_TIMESTAMP 订单已经到达支付截止时间，当前时间一定是大于等于支付过期时间的
    // CURRENT_TIMESTAMP 是 JPQL 内置的日期时间函数，用于获取数据库服务器的当前日期和时间
    // CURRENT_TIMESTAMP(3) 默认精度是秒，这里精确到 毫秒
    // nativeQuery-当前使用的是 MySQL 特定的毫秒精度写法，不直接依赖你当前版本的 JPQL 对该语法的支持。
    @Modifying
    @Query(value = "UPDATE `order` " +
            "SET status = 5 " +
            "WHERE status = 1 " +
            "AND id = :oid " +
            "AND expired_time <= CURRENT_TIMESTAMP(3)",
            nativeQuery = true)
    int cancelOrder(@Param("oid") Long oid);
}
