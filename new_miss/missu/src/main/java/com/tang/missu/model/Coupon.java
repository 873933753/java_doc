package com.tang.missu.model;

import lombok.Getter;
import lombok.Setter;

import javax.persistence.*;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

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

    @Column(name = "start_time")
    private Instant startTime;

    @Column(name = "end_time")
    private Instant endTime;

    @Size(max = 255)
    @Column(name = "description")
    private String description;

    @Column(name = "full_money", precision = 10, scale = 2)
    private BigDecimal fullMoney;

    @Column(name = "minus", precision = 10, scale = 2)
    private BigDecimal minus;

    @Column(name = "rate", precision = 10, scale = 2)
    private BigDecimal rate;

    @NotNull
    @Column(name = "type", nullable = false)
    private Short type;


    @Column(name = "valitiy", columnDefinition = "int UNSIGNED")
    private Long valitiy;

    @Column(name = "activity_id", columnDefinition = "int UNSIGNED")
    private Long activityId;

    @Size(max = 255)
    @Column(name = "remark")
    private String remark;

    @Column(name = "whole_store", columnDefinition = "tinyint UNSIGNED")
    private Short wholeStore;


}