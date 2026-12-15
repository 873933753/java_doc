package com.tang.missu.bo;

import lombok.Getter;
import lombok.Setter;
import org.springframework.stereotype.Service;

// BO层用于业务代码之间的数据转换
// 这里是将redis中key解析出来给userId，orderId，couponId
@Getter
@Setter
public class OrderMessageBO {
    private Long orderId;
    private Long couponId;
    private Long userId;
    private String message;

    public OrderMessageBO(String message) {
        this.message = message;
        this.parseId(message);
    }

    private void parseId(String message) {
        String[] temp = message.split(",");
        this.userId = Long.valueOf(temp[0]);
        this.orderId = Long.valueOf(temp[1]);
        this.couponId = Long.valueOf(temp[2]);
    }
}
