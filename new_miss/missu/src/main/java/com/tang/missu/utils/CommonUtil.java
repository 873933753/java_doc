package com.tang.missu.utils;

import com.tang.missu.bo.PageCounter;

import java.math.BigDecimal;
import java.util.Calendar;
import java.util.Date;

public class CommonUtil {
    // 封装方法 - 将前端传入的start和count处理为 page 和 size
    public static PageCounter convertToPageParameter(Integer start, Integer count){
        int pageNum = start / count;

        PageCounter pageCounter = PageCounter.builder()
                .page(pageNum)
                .size(count)
                .build();
        return pageCounter;
    }


    /* 用于判断活动时间是否过期 */
    public static Boolean isInTimeLine(Date date, Date start, Date end){
        Long dateTime = date.getTime();
        Long startTime = start.getTime();
        Long endTime = end.getTime();
        if(dateTime>startTime && dateTime<endTime){
            return true;
        }
        return false;
    }

    /**
     * 时间计算 - 日历类+秒，返回一个Calendar
     * 用处 - 计算订单有效支付时间
     */
    public static Calendar addSomeSeconds(Calendar calendar, int seconds){
        calendar.add(Calendar.SECOND, seconds);
        return calendar;
    }


    // 判断订单是否过期
    //period 单位：秒
    // 1)这个isOutOfDate是没有存expiredTime的比较方式，用createTime+period
    public static Boolean isOutOfDate(Date startTime, Long period) {
        Long now = Calendar.getInstance().getTimeInMillis();
        Long startTimeStamp = startTime.getTime();
        Long periodMillSecond = period * 1000;
        if (now > (startTimeStamp + periodMillSecond)) {
            return true;
        }
        return false;
    }

    public static Boolean isOutOfDate(Date expiredTime) {
        Long now = Calendar.getInstance().getTimeInMillis();
        Long expiredTimeStamp = expiredTime.getTime();
        if(now > expiredTimeStamp){
            return true;
        }
        return false;
    }

    // 元 -> 分 (微信支付中下单提交需要是分)
    public static String yuanToFenPlainString(BigDecimal p){
        p = p.multiply(new BigDecimal("100"));
        return CommonUtil.toPlain(p);
    }

    public static String toPlain(BigDecimal p){
        return p.stripTrailingZeros().toPlainString();
    }

    // 生成10位的时间戳 - 秒级
    public static String timestamp10() {
        long timestamp13 = Calendar.getInstance().getTimeInMillis();
        String timestamp13Str = Long.toString(timestamp13);
        return timestamp13Str.substring(0, timestamp13Str.length() - 3);
    }
}
