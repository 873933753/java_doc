package com.tang.missu.core.enumeration;

import java.util.stream.Stream;

/* 优惠券类型 */
// 根据优惠券类型计算优惠的金额
public enum CouponType {
    FULL_MINUS(1, "满减券"),
    FULL_OFF(2, "满减折扣券"),
    NO_THRESHOLD_MINUS(3, "无门槛减除券");

    private final int value;
    private final String description;

    CouponType(int value, String description) {
        this.value = value;
        this.description = description;
    }

    public int value() {
        return this.value;
    }

    public String description() {
        return this.description;
    }

    public static CouponType toType(int value) {
        return Stream.of(CouponType.values())
                .filter(c -> c.value == value)
                .findAny()
                .orElse(null);
    }
}
