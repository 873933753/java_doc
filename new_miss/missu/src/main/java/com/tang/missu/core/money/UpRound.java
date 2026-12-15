package com.tang.missu.core.money;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class UpRound implements IMoneyDiscount{
    @Override
    public BigDecimal discount(BigDecimal original, BigDecimal discount) {
        BigDecimal actualMoney = original.multiply(discount);
        // RoundingMode 为 up -> 进 1
        return actualMoney.setScale(2, RoundingMode.UP);
    }
}
