package com.tang.missu.model;

import com.tang.missu.bo.SkuOrderBO;
import com.tang.missu.dto.SkuInfoDTO;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

// OrderSku不是一张表，是要插入到数据中的订单模型
@Getter
@Setter
@NoArgsConstructor
public class OrderSku {
    private Long id;
    private Long spuId;
    private BigDecimal finalPrice; // 单价*数量
    private BigDecimal singlePrice; // 一个sku的单价
    private List<String> specValues; // 当前sku的规格值
    private Integer count; // 当前订单sku购买的数量
    private String img;
    private String title;

    // skuDto - 前端传的，sku - 是服务端查出来的，价格不能从前端取出不可信
    public OrderSku(Sku sku, SkuInfoDTO skuDto){
        this.id = sku.getId();
        this.spuId = sku.getSpuId();
        this.finalPrice = sku.getActualPrice().multiply(new BigDecimal(skuDto.getCount())).setScale(2, RoundingMode.HALF_EVEN);
        this.singlePrice = sku.getActualPrice();
        this.count = skuDto.getCount();
        this.img = sku.getImg();
        this.title = sku.getTitle();
        this.specValues = sku.getSpecValueList();// 获取一组所有规格值
    }
}
