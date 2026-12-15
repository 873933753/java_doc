package com.tang.missu.dto;

import lombok.Getter;
import lombok.Setter;

import javax.validation.constraints.DecimalMax;
import javax.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
public class OrderDTO {

    /* 为何前端需要传价格？ */
    @DecimalMin(value = "0.00", message = "不在合法范围内")
    @DecimalMax(value = "99999999.99", message = "不在合法范围内")
    private BigDecimal totalPrice;

    private BigDecimal finalTotalPrice;

    // 优惠券id
    private Long couponId;

    // sku List
    private List<SkuInfoDTO> skuInfoList;

    // 用户地址
    private OrderAddressDTO address;
}
