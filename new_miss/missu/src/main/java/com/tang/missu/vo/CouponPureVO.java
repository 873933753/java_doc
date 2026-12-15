package com.tang.missu.vo;


import com.tang.missu.model.Coupon;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.beans.BeanUtils;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/* 优惠券数据精简 - 将导航属性category去掉了*/
@Getter
@Setter
@NoArgsConstructor
public class CouponPureVO {
    private Long id;
    private String title;
    private Date startTime;
    private Date endTime;
    private String description;
    private BigDecimal fullMoney;
    private BigDecimal minus;
    private BigDecimal rate;
    private Integer type;
    private String remark;
    private Boolean wholeStore;

    // 属性复制
    // 把实体 Coupon 的属性复制到 CouponPureVO 当前对象
    public CouponPureVO(Coupon coupon){
        BeanUtils.copyProperties(coupon,this);
    }
    // 数据精简后的优惠券列表
    public static List<CouponPureVO> getList(List<Coupon> couponList){
        return couponList.stream()
                .map(CouponPureVO::new)
                .collect(Collectors.toList());
    }
}
