package com.tang.missu.model;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "activity")
public class Activity extends BaseModel{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "int UNSIGNED not null")
    private Long id;

    @Size(max = 60)
    @Column(name = "title", length = 60)
    private String title;

    @Size(max = 255)
    @Column(name = "description")
    private String description;

    // 活动的起始时间 不等同于 优惠券的使用时间
    @NotNull
    @Column(name = "start_time", nullable = false)
    private Timestamp startTime;

    @NotNull
    @Column(name = "end_time", nullable = false)
    private Timestamp endTime;


    @Size(max = 60)
    @Column(name = "remark", length = 60)
    private String remark;

    // 活动上下架状态
    @Column(name = "online", columnDefinition = "tinyint UNSIGNED")
    private Short online;

    // 活动入口图片
    @Size(max = 255)
    @Column(name = "entrance_img")
    private String entranceImg;

    // 活动顶部图片
    @Size(max = 255)
    @Column(name = "internal_top_img")
    private String internalTopImg;

    @Size(max = 20)
    @NotNull
    @Column(name = "name", nullable = false, length = 20)
    private String name;

    /* coupon ， avtivity 和 coupon一对多的关系，通过 activity_id 关联，无中间表 */
    @OneToMany
    @JoinColumn(name = "activity_id") // 关联外键名 - 通过外键建立关系
    private List<Coupon> couponList;

}