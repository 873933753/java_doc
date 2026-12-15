package com.tang.missu.bo;

import com.tang.missu.dto.SkuInfoDTO;
import com.tang.missu.model.Sku;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;


@Getter
@Setter
public class SkuOrderBO {
    private BigDecimal actualPrice;
    private Integer count;
    private Long categoryId;

    // 构造函数
    public SkuOrderBO(Sku sku, SkuInfoDTO skuInfoDTO){
        this.actualPrice = sku.getActualPrice();
        this.count = skuInfoDTO.getCount();
        this.categoryId = sku.getCategoryId();
    }

    // 获取一个sku的总价
    public BigDecimal getTotalPrice(){
        return this.actualPrice.multiply(new BigDecimal(this.count));
    }
}
