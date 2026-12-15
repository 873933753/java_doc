package com.tang.missu.vo;

import com.tang.missu.model.Activity;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.stream.Collectors;

// ActivityCouponVO 继承 ActivityPureVO
@Getter
@Setter
public class ActivityCouponVO extends ActivityPureVO{
    private List<CouponPureVO> coupons;


    // 遍历coupon将couponList传到CouponPureVO中
    public ActivityCouponVO(Activity activity){
        super(activity);
        // activity.getCouponList() 是查 couponList
        /* 1）activity.getCouponList() 取得当前活动的优惠券集合。
           Hibernate 可能先返回一个延迟加载的集合对象，此时 SQL 还没执行。
        *  2）.stream() 为遍历这个集合创建 Stream。
            当 Stream 开始读取集合内容时，如果集合尚未加载，Hibernate 就会按当前活动的 ID 查询。
            假设 activity.id = 12，查询相当于 SELECT * FROM coupon WHERE activity_id = 12。
        *  3）.map(c -> new CouponPureVO(c)) 把查到的每个 Coupon 实体转换成用于接口响应的 CouponPureVO。
              c 就是当前处理的那张优惠券。
           4).collect(Collectors.toList()) 执行 Stream 的遍历和转换，
              把结果收集成一个新列表，再赋值给左边的 couponList
        * */
        coupons = activity.getCouponList()
                .stream().map(c ->{
                    return new CouponPureVO(c);
                }).collect(Collectors.toList());
    }
}
