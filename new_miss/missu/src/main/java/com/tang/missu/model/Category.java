package com.tang.missu.model;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "category")
public class Category extends BaseModel{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "int UNSIGNED not null")
    private Long id;

    @Size(max = 255)
    @NotNull
    @Column(name = "name", nullable = false)
    private String name;

    @Size(max = 255)
    @Column(name = "description")
    private String description;

    @Column(name = "is_root", columnDefinition = "tinyint UNSIGNED not null")
    private Boolean isRoot;

    @Column(name = "parent_id", columnDefinition = "int UNSIGNED")
    private Long parentId;

    @Size(max = 255)
    @Column(name = "img")
    private String img;

    @Column(name = "`index`", columnDefinition = "int UNSIGNED")
    private Long index; // 排序

    @Column(name = "online", columnDefinition = "int UNSIGNED")
    private Long online;

    @Column(name = "level", columnDefinition = "int UNSIGNED")
    private Long level;


    // coupon - categoty分类和优惠券coupon 多对多
    // 从分类查优惠券：
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name="coupon_category",
            joinColumns = @JoinColumn(name = "category_id"),
            inverseJoinColumns = @JoinColumn(name="coupon_id"))
    private List<Coupon> couponList;

}