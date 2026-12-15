package com.tang.missu.logic;

import com.tang.missu.bo.SkuOrderBO;
import com.tang.missu.dto.OrderDTO;
import com.tang.missu.dto.SkuInfoDTO;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.model.OrderSku;
import com.tang.missu.model.Sku;
import lombok.Getter;
import lombok.Value;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

// 调用关系：OrderService -> OrderChecker -> CouponChecker
// OrderChecker职责：订单校验，返回数据
public class OrderChecker {
    private final OrderDTO orderDTO; // 前端传的数据
    private final List<Sku> serverSkuList;//服务端的sku数据
    private final CouponChecker couponChecker;
    private final Integer maxSkuLimit;

    @Getter // 打上@Getter让外部能访问到 orderSkuList
    private List<OrderSku> orderSkuList = new ArrayList<>(); // 需要组装的数据


    public OrderChecker(OrderDTO orderDTO, List<Sku> serverSkuList, CouponChecker couponChecker, Integer maxSkuLimit) {
        this.orderDTO = orderDTO;
        this.serverSkuList = serverSkuList;
        this.couponChecker = couponChecker;
        this.maxSkuLimit = maxSkuLimit;
    }

    /* 校验
    * 1. orderTotalPrice 和 serverTotalPrice - 校验所有订单的原价前后端是否一致（CouponChecker中校验的是最终价FinalTotalPrice）
    * 2.下架
    * 3.售罄
    * 4.超出库存
    * 5.超出sku最大购买限制
    * 6.优惠券-CouponChecker
    * */
    public void isOK(){
        // 数据准备：服务端serverTotalPrice
        BigDecimal serverTotalPrice = new BigDecimal("0");
        List<SkuOrderBO> skuOrderBOList = new ArrayList<>();

        // 1- 下架判断
        this.skuNotOnSale(orderDTO.getSkuInfoList().size(),this.serverSkuList.size());

        /*====== 这段代码的作用?=====*/
        // 用同一个下标 i，分别取出服务端的 SKU（sku）和前端提交的订单项（skuInfoDTO）,使得前后端的sku顺序对应
        // 这里serverSkuList是通过前端提交过来的信息查找出来的，所以是这里前后端的排序是一样的
        for (int i = 0; i < this.serverSkuList.size() ; i++) {
            Sku sku = this.serverSkuList.get(i);
            SkuInfoDTO skuInfoDTO = this.orderDTO.getSkuInfoList().get(i);

            // 校验单个sku
            // 2 - 售罄
            this.containsSoldOutSku(sku);
            // 3 - 超卖
            this.beyondSkuStock(sku,skuInfoDTO);
            // 4 - 超出sku最大购买限制
            this.beyondMaxSkuLimit(skuInfoDTO);

            // serverTotalPrice的计算 = 每个sku总价格相加
            serverTotalPrice = serverTotalPrice.add(this.calculateSkuOrderPrice(sku, skuInfoDTO));
            skuOrderBOList.add(new SkuOrderBO(sku, skuInfoDTO));

            // 组装数据
            this.orderSkuList.add(new OrderSku(sku, skuInfoDTO));
        }

        // 5 - 比较总价等
        this.totalPriceIsOk(orderDTO.getTotalPrice(), serverTotalPrice);

        // 6- 优惠券的校验
        if (this.couponChecker != null) {
            this.couponChecker.isOk();
            this.couponChecker.canBeUsed(skuOrderBOList, serverTotalPrice);
            this.couponChecker.finalTotalPriceIsOk(orderDTO.getFinalTotalPrice(), serverTotalPrice);
        }else{
            // 未使用优惠券时 校验 最终价
            this.totalPriceIsOk(orderDTO.getFinalTotalPrice(),serverTotalPrice);
        }
    }


    /*1- 判断当前订单是否有已下架的sku*/
    // 用前后端sku的数量对比（因为后端查出来的sku是过滤了未删除未下架的，所以如何已下架是查不出来的，前后端值不等）
    private void skuNotOnSale(int count1, int count2) {
        if (count1 != count2) {
            throw new ParameterException(50002);
        }
    }

    /* 2- sku售罄判断 */
    // 这里只能是初步的预判，因为查出来的可能不是0，但是下一个瞬间就是0了
    private void containsSoldOutSku(Sku sku) {
        if (sku.getStock() == 0) {
            throw new ParameterException(50001);
        }
    }

    /* 3- sku超卖 */
    // 服务端的stock < 前端需要的stock
    private void beyondSkuStock(Sku sku, SkuInfoDTO skuInfoDTO) {
        if (sku.getStock() < skuInfoDTO.getCount()) {
            throw new ParameterException(50003);
        }
    }

    /* 4- 超出sku最大购买限制*/
    // maxSkuLimit在配置文件中,注意普通的类不能用@的方式读取配置文件，所以传进来
    private void beyondMaxSkuLimit(SkuInfoDTO skuInfoDTO) {
        if (skuInfoDTO.getCount() > this.maxSkuLimit) {
            throw new ParameterException(50004);
        }
    }


    // 计算一种sku的总价格
    private BigDecimal calculateSkuOrderPrice(Sku sku, SkuInfoDTO skuInfoDTO) {
        if (skuInfoDTO.getCount() <= 0) {
            throw new ParameterException(50007);
        }
        return sku.getActualPrice().multiply(new BigDecimal(skuInfoDTO.getCount()));
    }

    /* 5- 比较前后端总价是否相等 */
    private void totalPriceIsOk(BigDecimal orderTotalPrice, BigDecimal serverTotalPrice) {
        if (orderTotalPrice.compareTo(serverTotalPrice) != 0) {
            throw new ParameterException(50005);
        }
    }


    // 其他数据提供-主图，标题，总数量，外部可访问
    public String getLeaderImg() {
        return this.serverSkuList.get(0).getImg();
    }

    public String getLeaderTitle() {
        return this.serverSkuList.get(0).getTitle();
    }

    public Integer getTotalCount() {
        return this.orderDTO.getSkuInfoList()
                .stream()
                .map(SkuInfoDTO::getCount)
                .reduce(Integer::sum)
                .orElse(0);
    }
}
