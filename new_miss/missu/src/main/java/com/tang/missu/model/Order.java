package com.tang.missu.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.tang.missu.core.enumeration.OrderStatus;
import com.tang.missu.dto.OrderAddressDTO;
import com.tang.missu.utils.CommonUtil;
import com.tang.missu.utils.GenericAndJson;
import lombok.*;

import javax.persistence.*;
import javax.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import java.util.List;

@Getter
@Setter
@Entity
@Table(name = "`order`") // 因为order在springboot中是关键字，所以要用`order`包起来
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Order extends BaseModel{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "int UNSIGNED not null")
    private Long id;

    @Size(max = 20)
    @Column(name = "order_no", length = 20)
    private String orderNo;

    @Column(name = "user_id", columnDefinition = "int UNSIGNED")
    private Long userId;

    // 订单的总价格 - 原始价格
    @Column(name = "total_price", precision = 10, scale = 2)
    private BigDecimal totalPrice;

    // 订单的总sku - 是sku个数不是商品（spu）件数，spu不是具体的商品
    @Column(name = "total_count", columnDefinition = "int UNSIGNED")
    private Long totalCount;


    /* 订单快照信息 */
    @Size(max = 255)
    @Column(name = "snap_img")
    private String snapImg;

    @Size(max = 255)
    @Column(name = "snap_title")
    private String snapTitle;

    @Lob
    @Column(name = "snap_items")
    private String snapItems;

    @Lob
    @Column(name = "snap_address")
    private String snapAddress;

    /*支付信息*/
    @Size(max = 255)
    @Column(name = "prepay_id")
    private String prepayId;

    // 最终支付金额
    @Column(name = "final_total_price", precision = 10, scale = 2)
    private BigDecimal finalTotalPrice;

    // 订单状态
    @Column(name = "status", columnDefinition = "tinyint UNSIGNED")
    private Integer status;

    // 订单过期时间
    @Column(name = "expired_time")
    private Date expiredTime;

    // 订单创建时间 - 代码中写入的
    @Column(name = "placed_time")
    private Date placedTime;



    // 疑问：json - string的处理
    public void setSnapItems(List<OrderSku> orderSkuList) {
        if (orderSkuList.isEmpty()) {
            return;
        }
        this.snapItems = GenericAndJson.objectToJson(orderSkuList);
    }

    public List<OrderSku> getSnapItems() {
        return GenericAndJson.jsonToObject(this.snapItems,
                new TypeReference<List<OrderSku>>() {
                });
    }


    public OrderAddressDTO getSnapAddress() {
        if (this.snapAddress == null) {
            return null;
        }
        return GenericAndJson.jsonToObject(this.snapAddress,
                new TypeReference<OrderAddressDTO>() {
                });
    }

    public void setSnapAddress(OrderAddressDTO address) {
        this.snapAddress = GenericAndJson.objectToJson(address);
    }


    @JsonIgnore
    public OrderStatus getStatusEnum() {
        return OrderStatus.toType(this.status);
    }

    // 判断当前订单是否需要被取消 - 用于支付的时候的判断（只有待支付且未过期的订单需要支付）
    public Boolean needCancel() {
        // 如果不是待支付状态 - 需要取消
        if (!this.getStatusEnum().equals(OrderStatus.UNPAID)) {
            return true;
        }
        // 如果过期 - 需要取消
        boolean isOutOfDate = CommonUtil.isOutOfDate(this.getExpiredTime());
        if (isOutOfDate) {
            return true;
        }
        return false;
    }

}