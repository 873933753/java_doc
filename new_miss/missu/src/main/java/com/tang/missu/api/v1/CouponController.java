package com.tang.missu.api.v1;

import com.tang.missu.core.LocalUser;
import com.tang.missu.core.enumeration.CouponStatus;
import com.tang.missu.core.interceptors.ScopeLevel;
import com.tang.missu.exception.CreateSuccess;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.model.Coupon;
import com.tang.missu.model.User;
import com.tang.missu.service.CouponService;
import com.tang.missu.vo.CouponCategoryVO;
import com.tang.missu.vo.CouponPureVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/coupon")
public class CouponController {
    @Autowired
    private CouponService couponService;

    /* 根据分类查优惠券列表 */
    @GetMapping("/by/category/{cid}")
    public List<CouponPureVO> getCouponListByCategory(@PathVariable Long cid){
        List<Coupon> couponList = couponService.getByCategory(cid);
        if(couponList.isEmpty()){
            return Collections.emptyList();
        }
        List<CouponPureVO> vos = CouponPureVO.getList(couponList);
        return vos;
    }

    /* 无分类 - 获取全场券 */
    @GetMapping("/whole_store")
    public List<CouponPureVO> getWholeStoreCouponList(){
        List<Coupon> couponList = couponService.getByWholeStore();
        if(couponList.isEmpty()){
            return Collections.emptyList();
        }
        List<CouponPureVO> vos = CouponPureVO.getList(couponList);
        return vos;
    }


    /* 用户领取优惠券 - 有权限 */
    @ScopeLevel()
    @PostMapping("/collect/{id}")
    public void collectCoupon(@PathVariable Long id){
        Long uid = LocalUser.getUser().getId();
        couponService.collectOneCoupon(uid,id);
        throw new CreateSuccess(0);
    }


    /* 获取我的优惠券（根据状态筛选） */
    @ScopeLevel()
    @GetMapping("/myself/by/status/{status}")
    public List<CouponPureVO> getMyCouponByStatus(@PathVariable Integer status){
        Long uid = LocalUser.getUser().getId(); // 当前用户的uid
//        List<Coupon> couponList; // 当前用户的优惠券

        // 初始化为空列表，避免 null 指针
        List<Coupon> couponList = Collections.emptyList();

        // 优惠券状态
        CouponStatus couponStatus = CouponStatus.toType(status);
        // 前端如果传了其他status
        // CouponStatus 只定义了 1（可使用）、2（已使用）和 3（已过期）。CouponStatus.toType(4) 找不到匹配项，返回 null
        if (couponStatus == null) {
            throw new ParameterException(40001);
        }

        // 3种优惠券状态是不同的查询
        switch (couponStatus){
            case AVAILABLE:
                couponList = couponService.getMyAvailableCoupons(uid);
                break;
            case USED:
                couponList = couponService.getMyUsedCoupons(uid);
                break;
            case EXPIRED:
                couponList = couponService.getMyExpiredCoupons(uid);
                break;
        }

        List<CouponPureVO> vos = CouponPureVO.getList(couponList);
        return vos;
    }

    /* 获取用户的可用优惠券 */
    // 用于结算的时候选择优惠券,这里返回的优惠券列表会带categories（可用的分类），用于前端显示哪些分类可用
    @ScopeLevel()
    @GetMapping("/myself/available/with_category")
    public List<CouponCategoryVO> getUserCouponWithCategory(){
        User user = LocalUser.getUser();
        List<Coupon> coupons = couponService.getMyAvailableCoupons(user.getId());
        if (coupons.isEmpty()){
            return Collections.emptyList();
        }
        return coupons.stream().map(coupon -> {
            CouponCategoryVO vo = new CouponCategoryVO(coupon);
            return vo;
        }).collect(Collectors.toList());
    }

}
