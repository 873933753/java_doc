package com.tang.missu.logic;

import com.tang.missu.bo.SkuOrderBO;
import com.tang.missu.core.enumeration.CouponType;
import com.tang.missu.core.money.IMoneyDiscount;
import com.tang.missu.exception.http.ForbiddenException;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.model.Category;
import com.tang.missu.model.Coupon;
import com.tang.missu.utils.CommonUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

@Service
@Scope("prototype") // 多例模式
public class CouponChecker {

    @Autowired
    private IMoneyDiscount iMoneyDiscount;

    private final Coupon coupon;

    public  CouponChecker(Coupon coupon){
        // 传尽量的参数放在成员变量中
        this.coupon = coupon;
    }

    /* 校验维度
    * 1. isOk - 校验优惠券是否过期
    * 2. finalTotalPriceIsOk - 满减券的金额核对
    * 3. canBeUsed - 优惠券能否使用
    * */

    // 校验 - 检查优惠券是否在可用时间内
    public void isOk(){
        // 优惠券状态校验 - 不要使用status，状态不可信
        Date now = new Date();
        Boolean isInTimeLine = CommonUtil.isInTimeLine(now,this.coupon.getStartTime(),this.coupon.getEndTime());
        if (!isInTimeLine){
            throw new ForbiddenException(40005);
        }
    }


    // 校验最终价格 - 前后端计算的两个价格比对，一致则校验通过，否则不通过
    // orderFinalTotalPrice 是前端计算的最终价，serverTotalPrice 是服务端计算的总价
    public void finalTotalPriceIsOk(BigDecimal orderFinalTotalPrice,BigDecimal serverTotalPrice){
        // 服务端计算的最终价 = 总价 - 优惠券
        BigDecimal serverFinalTotalPrice;

        // 根据优惠券类型计算优惠券的金额
        CouponType couponType = CouponType.toType(this.coupon.getType());
        switch (couponType){
            case FULL_MINUS:// 满减券 -> 总价 - 折扣
            case NO_THRESHOLD_MINUS: //无门槛满减
                // BigDecimal类型不能减，是字符串类型，用.subtract
                serverFinalTotalPrice = serverTotalPrice.subtract(this.coupon.getMinus());
                // 需要验证满减金额是否大于0
                if (serverFinalTotalPrice.compareTo(new BigDecimal("0")) <=0 ){
                    throw new ParameterException(50008);
                }
                break;
            case FULL_OFF:// 满减折扣券：满金额 * 折扣
                serverFinalTotalPrice = this.iMoneyDiscount.discount(serverTotalPrice,this.coupon.getRate());
                break;
//            case NO_THRESHOLD_MINUS://无门槛满减
//                serverFinalTotalPrice = serverTotalPrice.subtract(this.coupon.getMinus());
//                // 需要验证满减金额是否大于0
//                if (serverFinalTotalPrice.compareTo(new BigDecimal("0")) <=0 ){
//                    throw new ParameterException(50008);
//                }
//                break;
            default: // 非法枚举值
                throw new ParameterException(40009);

        }

        // 将服务端计算的价格和前端对比
        int compare = serverFinalTotalPrice.compareTo(orderFinalTotalPrice);
        if (compare !=0){
            throw new ForbiddenException(50008);
        }


    }

    /* 优惠券可以使用 */
    /* 需要的参数
    * sku price 来自 sku_model
    * sku count 来自 order
    * sku categoryId 来自sku_model
    * coupon category 来自coupon_model
    * */
    public void canBeUsed(List<SkuOrderBO> skuOrderBOList,BigDecimal serverTotalPrice){
        // 当前优惠券所属分类下所有商品的总价格 - 需要和优惠券使用门槛进行比较，是否达到该分类的满减价格
        BigDecimal orderCategoryPrice;

        // 1-如果是全场券，不用分类
        if(this.coupon.getWholeStore()){
            orderCategoryPrice = serverTotalPrice;
        }else{
            // 多分类：需要计算每个分类下的商品的总价
            // 1.常规写法（可读性差）： 两个for循环-外层循环分类，内层循环分类下的sku
            // 2.reduce

            // 计算cidList
            List<Long> cidList = this.coupon.getCategoryList()
                    .stream()
                    .map(Category::getId)
                    .collect(Collectors.toList());
            orderCategoryPrice = this.getSumByCategoryList(skuOrderBOList,cidList);
        }

        /* 价格计算出来后需要和门槛比较，才能判断是否可以使用该优惠券 */
        this.couponCanBeUsed(orderCategoryPrice);

    }


    // 检查优惠券是否达到门槛
    private void couponCanBeUsed(BigDecimal orderCategoryPrice) {
        switch (CouponType.toType(this.coupon.getType())) {
            case FULL_OFF:
            case FULL_MINUS:
                int compare = this.coupon.getFullMoney().compareTo(orderCategoryPrice);
                if (compare > 0) {
                    throw new ParameterException(40008);
                }
                break;
            case NO_THRESHOLD_MINUS:
                break;
            default:
                throw new ParameterException(40009);
        }
    }


    // 自定义方法：求一个分类下的左右sku的总价(双重for循环的第二层)
    public BigDecimal getSumByCategory(List<SkuOrderBO> skuOrderBOList,Long cid){
        BigDecimal sum = skuOrderBOList.stream()
                .filter(sku -> sku.getCategoryId().equals(cid)) // 先过滤出需要的分类的skuList
                .map(bo -> bo.getTotalPrice()) // 得到skuList的价格列表
                .reduce(BigDecimal::add) // 将skuList的价格列表累加 -> 得到该分类下的所有sku的总价
                .orElse(new BigDecimal("0")); // 空值则返回0 -  reduce返回Optional
        return sum;
    }

    // 自定义方法：求多个分类的总价(第一层循环)
    public BigDecimal getSumByCategoryList(List<SkuOrderBO> skuOrderBOList,List<Long> cidList){
        BigDecimal sums = cidList.stream()
                .map(cid -> this.getSumByCategory(skuOrderBOList,cid)) // 得到一个 分类的价格list
                .reduce(BigDecimal::add)
                .orElse(new BigDecimal("0"));
        return sums;
    }






}
