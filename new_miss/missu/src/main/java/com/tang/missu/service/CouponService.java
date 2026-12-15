package com.tang.missu.service;

import com.sun.org.apache.xpath.internal.operations.Bool;
import com.tang.missu.core.enumeration.CouponStatus;
import com.tang.missu.exception.http.NotFoundException;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.model.Activity;
import com.tang.missu.model.Coupon;
import com.tang.missu.model.UserCoupon;
import com.tang.missu.respoitory.ActivityRepository;
import com.tang.missu.respoitory.CouponRepository;
import com.tang.missu.respoitory.UserCouponRepository;
import com.tang.missu.utils.CommonUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Optional;

@Service
public class CouponService {
    @Autowired
    private  CouponRepository couponRepository;

    @Autowired
    private ActivityRepository activityRepository;

    @Autowired
    private UserCouponRepository userCouponRepository;


    public List<Coupon> getByCategory(Long cid){
        // 当前查出来的优惠券不能是过期的
        Date now = new Date();
        return couponRepository.findByCategory(cid,now);
    }

    /* 获取全场优惠券 */
    public List<Coupon> getByWholeStore(){
        Date now = new Date();
        return couponRepository.findByWholeStore(true,now);
    }

    /* 用户领取优惠券 */
    public void collectOneCoupon(Long uid,Long couponId){
        /* 1.需要验证优惠券是否存在 - 前端可能会传一个不存在的 couponId*/
        this.couponRepository
                .findById(couponId)
                .orElseThrow(() -> new NotFoundException(40004));

        /*  2. 验证优惠券是否过期 - 活动是否过期 */
        // 先获取优惠券对应的活动
        Activity activity = this.activityRepository
                .findByCouponListId(couponId)
                .orElseThrow(() -> new NotFoundException(40010));

        // 判断活动是否过期,比较 now 和 startTime及endTime
        Date now = new Date();
        Boolean isIn = CommonUtil.isInTimeLine(now,activity.getStartTime(),activity.getEndTime());
        if (!isIn){
            throw new ParameterException(40005);
        }

        /* 3.要验证用户是否已经领取过该优惠券了 */
        this.userCouponRepository
                .findFirstByUserIdAndCouponId(uid,couponId)
                .ifPresent( (uc) -> {
                    throw new ParameterException(40006);
                });

        /* 以上验证均通过 - 新增一条UserCoupon的记录 */
        UserCoupon userCouponNew = UserCoupon.builder()
                .userId(uid)
                .couponId(couponId)
                .status(CouponStatus.AVAILABLE.getValue())
                .createTime(now)
                .build();
        // 写入数据库
        userCouponRepository.save(userCouponNew);
    }

    /* 查询用户优惠券 */
    public List<Coupon> getMyAvailableCoupons(Long uid){
        Date now = new Date();
        return this.couponRepository.findMyAvailable(uid,now);
    }

    public List<Coupon> getMyUsedCoupons(Long uid){
        Date now = new Date();
        return this.couponRepository.findMyUsed(uid,now);
    }

    public List<Coupon> getMyExpiredCoupons(Long uid){
        Date now = new Date();
        return this.couponRepository.findMyExpired(uid,now);
    }
}
