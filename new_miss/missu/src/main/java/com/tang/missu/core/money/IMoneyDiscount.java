package com.tang.missu.core.money;

import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/* 计算折扣后的价格 */
// 折扣价格处理,下面有好几个实现，可以@Primary提高优先级
public interface IMoneyDiscount {
    // 两个参数：原价，折扣
    BigDecimal discount(BigDecimal original, BigDecimal discount);
}
