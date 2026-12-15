package com.tang.missu.core.enumeration;

import java.util.stream.Stream;

/* 优惠券的状态 */
public enum CouponStatus {
    AVAILABLE(1, "可以使用,未过期"),
    USED(2, "已使用"),
    EXPIRED(3, "未使用，已过期");

    private Integer value;

    // 获取枚举的值，否则CouponStatus.AVAILABLE 是枚举类型
    public Integer getValue() {
        return this.value;
    }


    CouponStatus(Integer value, String description) {
        this.value = value;
    }

    // 是的switch可以直接用 AVAILABLE
    public static CouponStatus toType(int value) {
        return Stream.of(CouponStatus.values())
                .filter(c -> c.value == value)
                .findAny()
                .orElse(null);
    }
}
