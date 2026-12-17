package com.tang.missu.respoitory;

import com.tang.missu.model.UserCoupon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface UserCouponRepository extends JpaRepository<UserCoupon,Long> {
    Optional<UserCoupon> findFirstByUserIdAndCouponId(Long uid, Long couponId);

    // 用于查用户是否已经领取了某优惠券-根据状态查
    Optional<UserCoupon> findFirstByUserIdAndCouponIdAndStatus(Long uid, Long couponId,Integer status);

    /* 优惠券核销 */
    @Modifying
    @Query("update UserCoupon uc\n" +
            "set uc.status = 2,uc.orderId = :oid\n" +
            "where uc.userId = :uid \n" +
            "and uc.couponId = :couponId\n" +
            "and uc.status = 1\n" +  // 必须加上uc.status=1和orderId为null，确保券未使用
            "and uc.orderId is null")
    int writeOff(Long couponId,Long oid,Long uid);

    /*归还优惠券*/
    // 将优惠券更新为可使用，且订单置空
    // 且是该笔订单的优惠券
    @Modifying
    @Query("update UserCoupon c \n" +
            "set c.status=1, c.orderId = null \n" +
            "where c.couponId=:couponId \n" +
            "and c.userId = :uid \n" +
            // 有订单且已使用的优惠券
            "and c.status = 2\n" +
            "and c.orderId = :oid")
    int returnBack(Long couponId, Long uid,Long oid);
}
