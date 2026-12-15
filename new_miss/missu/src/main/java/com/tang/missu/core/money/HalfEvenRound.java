package com.tang.missu.core.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class HalfEvenRound implements IMoneyDiscount{
    @Override
    public BigDecimal discount(BigDecimal original, BigDecimal discount) {
        BigDecimal actualMoney = original.multiply(discount);
        // RoundingMode 为 HALF_EVEN -> 银行家算法（四舍六入五成双）
        return actualMoney.setScale(2, RoundingMode.HALF_EVEN);
    }
}
