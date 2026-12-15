package com.tang.missu.service;

import com.tang.missu.core.LocalUser;
import com.tang.missu.core.enumeration.OrderStatus;
import com.tang.missu.core.wxConfig.WxPayProperties;
import com.tang.missu.exception.http.ForbiddenException;
import com.tang.missu.exception.http.NotFoundException;
import com.tang.missu.exception.http.ParameterException;
import com.tang.missu.exception.http.ServerErrorException;
import com.tang.missu.model.Order;
import com.tang.missu.respoitory.OrderRepository;
import com.tang.missu.utils.CommonUtil;
import com.wechat.pay.java.core.exception.HttpException;
import com.wechat.pay.java.core.exception.MalformedMessageException;
import com.wechat.pay.java.core.exception.ServiceException;
import com.wechat.pay.java.core.exception.ValidationException;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import com.wechat.pay.java.service.payments.jsapi.model.Amount;
import com.wechat.pay.java.service.payments.jsapi.model.Payer;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayRequest;
import com.wechat.pay.java.service.payments.jsapi.model.PrepayWithRequestPaymentResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.RandomStringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j // 少写一行 Logger 初始化代码，统一用 log 变量打日志
@Service
public class WxPaymentService {

    @Autowired
    private OrderRepository orderRepository;

    // 注入支付相关
    @Autowired
    private WxPayProperties wxPayProperties;

    @Autowired
    private JsapiServiceExtension jsapiServiceExtension;


    /* 流程：
    * 1.用户下单 -> 系统后端先生成商户订单号 out_trade_no。
    * 2.后端 -> 向微信下单(获取 预订单id)，传入商户订单号、金额和用户的 openid 等信息。微信下单成功后返回 prepay_id。
    * 3. 小程序调起收银台。后端把返回值拼成 package: "prepay_id=微信返回的值"，生成支付签名，再把参数交给小程序调用 wx.requestPayment
    * */

    /* 获取预订单 */
    // 先查该笔id的订单存在性
    public Map<String,String> preOrder(Long oid){
        Long uid = LocalUser.getUser().getId();
        Optional<Order> optionalOrder = this.orderRepository.findFirstByUserIdAndId(uid,oid);
        // 订单不存在
        Order order = optionalOrder.orElseThrow(() -> new NotFoundException(50009));
        // 订单是否有效 - 待支付且订单有效才走支付流程
        if(order.needCancel()){
            throw new ForbiddenException(50010);
        }

        // 5. 构建微信支付预下单请求参数
        PrepayRequest request = this.makePreOrderParams(order);

        // 6. 微信统一下单及异常处理
        PrepayWithRequestPaymentResponse response = this.unifiedOrder(request);

        // 7. 保存prepayId - 同一个订单如果未支付且在有效期内，下次可以直接用prepayId，不用再走统一下单流程
        // 提取prepayId
        String prepayId = this.extractPrepayId(response.getPackageVal());
        // 保存prepayId
        this.updateOrderPrepayId(order,prepayId);

        // 8. 返回小程序调起支付所需要的参数
        return this.makePayParams(response);
    }

    /**
     * 构建微信支付预下单请求参数
     *
     * 使用微信支付 API v3 官方 SDK。
     * 当前支付场景为微信小程序 JSAPI 支付。
     *
     * @param order 当前需要支付的本地订单
     * @return 微信支付预下单请求对象
     */
    private PrepayRequest makePreOrderParams(Order order) {

        // 1. 创建微信支付预下单请求对象
        PrepayRequest request = new PrepayRequest();

        // 2. 设置微信小程序 AppID
        // 必须与当前用户 OpenID 所属的小程序一致
        request.setAppid(wxPayProperties.getAppId());

        // 3. 设置微信支付商户号
        request.setMchid(wxPayProperties.getMerchantId());

        // 4. 设置商品描述
        // 用户在微信支付界面中可以看到该信息
        request.setDescription("Missu商城-商品订单");

        // 5. 设置商户订单号
        // 使用系统创建订单时生成的唯一订单编号
        // 后续支付回调时可以通过该编号查询本地订单
        request.setOutTradeNo(order.getOrderNo());

        // 6. 设置支付成功后的异步回调地址
        // 用户完成支付后，微信支付服务器会主动通知该地址
        request.setNotifyUrl(wxPayProperties.getNotifyUrl());

        // 7. 构建订单金额对象
        Amount amount = new Amount();

        // 获取数据库中订单的最终实付金额，单位为元
        // 这里需要使用优惠券抵扣后的金额
        BigDecimal finalPrice = order.getFinalTotalPrice();

        // 微信支付要求金额单位为分，且必须为整数
        // 例如：19.99元 -> 1999分
        // // 小数点向右移动两位；intValueExact - 精确转换为整数
        int totalFee = finalPrice.movePointRight(2).intValueExact();

        // 支付金额必须大于0
        if (totalFee <= 0) {
            throw new ParameterException(50011);
        }

        // 设置订单支付金额
        amount.setTotal(totalFee);

        // 设置支付币种，CNY 表示人民币
        amount.setCurrency("CNY");

        // 将金额对象设置到预下单请求中
        request.setAmount(amount);

        // 8. 构建付款人对象
        Payer payer = new Payer();

        // 获取当前登录用户的微信 OpenID
        String openid = LocalUser.getUser().getOpenid();

        // JSAPI 支付需要提供付款人的 OpenID
        if (openid == null || openid.trim().isEmpty()) {
            throw new ServerErrorException(50017);
        }

        payer.setOpenid(openid);

        // 将付款人对象设置到预下单请求中
        request.setPayer(payer);

        // 9. 返回构建完成的预下单请求对象
        return request;
    }


    // 统一下单异常判断
    /**
     * 微信支付统一下单
     *
     * 调用微信支付官方 SDK 完成预下单，
     * 并统一处理调用过程中产生的异常。
     *
     * @param request 微信支付预下单请求参数
     * @return 小程序调起支付所需要的参数
     */
    private PrepayWithRequestPaymentResponse unifiedOrder(PrepayRequest request) {
        try {
            // 调用微信支付 SDK 完成统一下单
            // SDK 会自动生成小程序调起支付所需的签名参数
            return this.jsapiServiceExtension.prepayWithRequestPayment(request);

        } catch (ServiceException e) {

            // 微信支付服务器返回业务异常
            // 例如请求参数错误、商户配置错误、订单已支付等
            log.error("微信支付统一下单失败，订单号：{}，错误码：{}",
                    request.getOutTradeNo(), e.getErrorCode());

            throw new ServerErrorException(50012);

        } catch (HttpException e) {

            // HTTP 请求异常，例如网络连接失败、请求超时
            // 请求超时时，微信服务器仍有可能已经创建了预支付订单
            log.error("微信支付请求异常，订单号：{}，异常类型：{}",
                    request.getOutTradeNo(), e.getClass().getSimpleName());

            throw new ServerErrorException(50013);

        } catch (ValidationException | MalformedMessageException e) {

            // 微信支付响应验签失败或响应数据解析异常
            log.error("微信支付响应异常，订单号：{}，异常类型：{}",
                    request.getOutTradeNo(), e.getClass().getSimpleName());

            throw new ServerErrorException(50014);
        }
    }


    // 提取prepayId
    /**
     * 从微信支付返回的 package 参数中提取 prepay_id
     *
     * 微信支付返回格式：
     * prepay_id=wx201410272009395522657a690389285100
     *
     * 数据库需要保存：
     * wx201410272009395522657a690389285100
     *
     * @param packageVal 微信支付返回的 package 参数
     * @return 微信支付预支付交易会话标识
     */
    private String extractPrepayId(String packageVal) {

        // 微信支付预支付标识的固定前缀
        String prefix = "prepay_id=";

        // 判断返回的数据是否符合预期格式
        if (packageVal == null || !packageVal.startsWith(prefix)) {
            throw new ServerErrorException(50015);
        }

        // 截取前缀后面的实际 prepayId
        String prepayId = packageVal.substring(prefix.length());

        // 校验 prepayId 是否为空
        if (prepayId.trim().isEmpty() || "null".equals(prepayId)) {
            throw new ServerErrorException(50015);
        }

        return prepayId;
    }

    // 保存prepayId并更新数据库
    /**
     * 保存微信支付预支付ID
     *
     * @param order 当前支付订单
     * @param prepayId 微信支付预支付ID
     */
    private void updateOrderPrepayId(Order order, String prepayId) {

        // 只允许更新待支付且未过期的订单
        int count = this.orderRepository.updatePrepayId(
                order.getId(),
                order.getUserId(),
                prepayId,
                OrderStatus.UNPAID.value()
        );

        // 没有更新成功，订单状态可能已经发生变化
        if (count == 0) {
            log.error("保存prepayId失败，订单号：{}",
                    order.getOrderNo());

            throw new ServerErrorException(50016);
        }
    }


    //  返回给小程序拉起支付的参数
    /**
     * 构建微信小程序调起支付所需要的参数
     *
     * 微信支付 API v3 官方 SDK 在预下单成功后，
     * 已经自动完成了以下操作：
     *
     * 1. 生成秒级时间戳。
     * 2. 生成随机字符串。
     * 3. 拼接 prepay_id。
     * 4. 使用商户 API 私钥生成 RSA 支付签名。
     *
     * 此处只需要将 SDK 返回的支付参数封装成 Map，
     * 提供给小程序调用 wx.requestPayment()。
     *
     * @param response 微信支付统一下单响应对象
     * @return 小程序调起支付所需要的参数
     */
    private Map<String, String> makePayParams(
            PrepayWithRequestPaymentResponse response) {

        Map<String, String> miniPayParams = new HashMap<>();

        // 1. 时间戳，单位为秒
        miniPayParams.put("timeStamp", response.getTimeStamp());

        // 2. 随机字符串
        miniPayParams.put("nonceStr", response.getNonceStr());

        // 3. 预支付交易会话标识
        // 格式为 prepay_id=wx123456789
        miniPayParams.put("package", response.getPackageVal());

        // 4. 签名算法，微信支付 API v3 使用 RSA
        miniPayParams.put("signType", response.getSignType());

        // 5. 支付签名，由官方 SDK 使用商户私钥生成
        miniPayParams.put("paySign", response.getPaySign());

        return miniPayParams;
    }

}
