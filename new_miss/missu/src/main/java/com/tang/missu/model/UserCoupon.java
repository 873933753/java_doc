package com.tang.missu.model;

import lombok.*;

import javax.persistence.*;
import java.time.Instant;
import java.util.Date;

@Getter
@Setter
@Entity
@Table(name = "user_coupon")
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserCoupon {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "int UNSIGNED not null")
    private Long id;

    @Column(name = "user_id", columnDefinition = "int UNSIGNED not null")
    private Long userId;

    @Column(name = "coupon_id", columnDefinition = "int UNSIGNED not null")
    private Long couponId;

    // 优惠券的使用状态：1:未使用，2：已使用， 3：已过期',
    @Column(name = "status", columnDefinition = "tinyint UNSIGNED not null")
    private Integer status;

    // 用户领取优惠券的时间
    @Column(name = "create_time")
    private Date createTime;

    // 优惠券使用的订单
    @Column(name = "order_id", columnDefinition = "int UNSIGNED")
    private Long orderId;

    @Column(name = "update_time")
    private Instant updateTime;


}