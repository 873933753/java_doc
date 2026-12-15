package com.tang.missu.lib;

import com.tang.missu.exception.http.ServerErrorException;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.model.Transaction;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 微信支付通知处理工具类
 *
 * 负责微信支付 API v3 回调通知的：
 * 1. 读取原始请求体
 * 2. 获取微信支付请求头
 * 3. 构建SDK请求参数
 * 4. 验证微信支付签名
 * 5. 解密支付通知数据
 *
 * 不涉及订单查询、订单状态修改等业务逻辑。
 */
@Component
public class WxNotify {

    /**
     * 微信支付通知解析器
     *
     * 由 WxPayConfig 中的 @Bean 创建，
     * Spring 自动注入。
     */
    @Autowired
    private NotificationParser notificationParser;

    /**
     * 解析微信支付回调通知
     *
     * @param request 微信支付服务器发送的HTTP请求
     * @return 验签、解密后的微信支付交易对象
     */
    public Transaction parseNotify(HttpServletRequest request) {

        // 1. 获取原始请求体
        String body = this.readNotify(request);

        // 2. 构建微信支付回调请求参数
        RequestParam requestParam =
                this.makeRequestParam(request, body);

        // 3. 调用官方SDK完成验签、解密和反序列化
        // 验签失败时SDK会自动抛出异常
        return this.notificationParser.parse(
                requestParam,
                Transaction.class
        );
    }

    /**
     * 读取微信支付回调的原始请求体
     *
     * 微信支付验签需要使用完整的原始请求体。
     * 不能修改原始JSON中的空格、换行符等内容。
     *
     * @param request HTTP请求
     * @return 原始JSON字符串
     */
    private String readNotify(HttpServletRequest request) {

        try {

            // 使用Spring提供的流处理工具读取完整请求体
            return StreamUtils.copyToString(
                    request.getInputStream(),
                    StandardCharsets.UTF_8
            );

        } catch (IOException e) {
            // 微信支付回调读取请求体失败
            throw new ServerErrorException(50027);
        }
    }

    /**
     * 构建微信支付SDK验签所需要的请求参数
     *
     * @param request HTTP请求
     * @param body 原始请求体
     * @return SDK通知请求参数
     */
    private RequestParam makeRequestParam(
            HttpServletRequest request, String body) {

        return new RequestParam.Builder()

                // 微信支付公钥ID或平台证书序列号
                .serialNumber(
                        request.getHeader("Wechatpay-Serial")
                )

                // 微信支付生成的随机字符串
                .nonce(
                        request.getHeader("Wechatpay-Nonce")
                )

                // 微信支付生成签名时的时间戳
                .timestamp(
                        request.getHeader("Wechatpay-Timestamp")
                )

                // 微信支付服务器生成的签名
                .signature(
                        request.getHeader("Wechatpay-Signature")
                )

                // 微信支付发送的原始请求体
                .body(body)

                .build();
    }
}