package com.tang.missu.core.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class HalfUpRound implements IMoneyDiscount{
    @Override
    public BigDecimal discount(BigDecimal original, BigDecimal discount) {
        BigDecimal actualMoney = original.multiply(discount);
        // RoundingMode 为 HALF_UP -> 四舍五入
        return actualMoney.setScale(2, RoundingMode.HALF_UP);
    }
}
