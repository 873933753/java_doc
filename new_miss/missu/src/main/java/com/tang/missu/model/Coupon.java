package com.tang.missu.model;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "coupon")
public class Coupon extends BaseModel{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "int UNSIGNED not null")
    private Long id;

    @Size(max = 255)
    @Column(name = "title")
    private String title;

    @Column(name = "start_time") // 优惠券使用的起始时间
    private Date startTime;

    @Column(name = "end_time")
    private Date endTime;

    @Size(max = 255)
    @Column(name = "description")
    private String description;

    // 满减 ： 满1000-500，full_money -> 1000,minus -> 500
    @Column(name = "full_money", precision = 10, scale = 2) // 优惠券满减的金额
    private BigDecimal fullMoney;

    @Column(name = "minus", precision = 10, scale = 2)
    private BigDecimal minus;

    // 折扣
    @Column(name = "rate", precision = 10, scale = 2)
    private BigDecimal rate;

    @Column(name = "valitiy", columnDefinition = "int UNSIGNED")
    private Long valitiy;

    @Column(name = "activity_id", columnDefinition = "int UNSIGNED")
    private Long activityId;

    // 优惠券的说明，给用户展示优惠券的适用范围等
    @Size(max = 255)
    @Column(name = "remark")
    private String remark;

    // 是否全场通用
    @Column(name = "whole_store", columnDefinition = "tinyint UNSIGNED")
    private Boolean wholeStore;

    // 优惠券类型：满减券，折扣券，无门槛券等等
    // 本项目设置了4种类型的优惠券：1. 满减券 2.折扣券 3.无门槛券 4.满金额折扣券
    @NotNull
    @Column(name = "type", nullable = false)
    private Short type;


    /* 券对应的分类列表 */
    /* coupon和category是多对多的关系 */
    // mappedBy = "couponList" 指向 Category 类里的 Java 属性 couponList
    // categoryList 就是“这张券关联的分类列表”。 mappedBy = "couponList" 是告诉 Hibernate：“怎么查这张配对表，已经写在 Category 的 couponList 上了。
    // 这里沿用那份配置，从优惠券这头查。”
    @ManyToMany(fetch = FetchType.LAZY,mappedBy = "couponList")
    // 设置导航属性 - categoryList
    /*“导航属性”只是说这个字段能带你从一个对象找到另一些对象。
    你原本只有一个 Coupon 对象，通过 getCategoryList() 就能拿到它关联的 Category 对象。
    这个“从券走到分类”的入口，就是 categoryList。
     */
    private List<Category> categoryList;

}