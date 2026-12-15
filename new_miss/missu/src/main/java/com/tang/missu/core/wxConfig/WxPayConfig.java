package com.tang.missu.core.wxConfig;

import com.wechat.pay.java.core.RSAPublicKeyConfig;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.service.payments.jsapi.JsapiServiceExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class WxPayConfig {

    private final WxPayProperties wxPayProperties;

    public WxPayConfig(WxPayProperties wxPayProperties) {
        this.wxPayProperties = wxPayProperties;
    }

    /**
     * 初始化微信支付 SDK 基础配置。
     *
     * 这里使用 RSAPublicKeyConfig，
     * 即微信支付公钥模式。
     *
     * SDK 根据该配置完成以下工作：
     *
     * 1. 使用商户 API 私钥对请求进行签名。
     * 2. 使用微信支付公钥验证响应签名。
     * 3. 使用微信支付公钥验证回调通知签名。
     * 4. 使用 API v3 密钥解密回调通知中的加密数据。
     *
     * 该配置对象同时实现了 SDK 的 Config 和
     * NotificationConfig 相关契约，
     * 因此可以同时提供给支付服务和回调解析器使用。
     *
     * @return 微信支付公钥模式配置对象
     */
    @Bean
    public RSAPublicKeyConfig rsaPublicKeyConfig() {
        // 为什么 appId 和 notifyUrl 没有在 WxPayConfig 中使用？
        // --- appId 和 notifyUrl 属于具体支付请求的参数，需要在创建预支付订单时设置

        return new RSAPublicKeyConfig.Builder()

                // 商户号
                // 用于标识当前发起支付请求的商户
                .merchantId(wxPayProperties.getMerchantId())

                // 商户 API 私钥文件路径
                // SDK 会读取该 PEM 文件并解析出 RSA 私钥
                // 用于请求签名以及小程序调起支付参数签名
                .privateKeyFromPath(wxPayProperties.getPrivateKeyPath())

                // 商户 API 证书序列号
                // 需要与上面配置的商户私钥相匹配
                .merchantSerialNumber(
                        wxPayProperties.getMerchantSerialNumber()
                )

                // 微信支付公钥文件路径
                // SDK 使用该公钥验证微信支付返回的响应和通知
                .publicKeyFromPath(wxPayProperties.getPublicKeyPath())

                // 微信支付公钥 ID
                // 需要与上面配置的微信支付公钥相匹配
                .publicKeyId(wxPayProperties.getPublicKeyId())

                // API v3 密钥
                // 用于解密微信支付异步回调中的加密数据
                .apiV3Key(wxPayProperties.getApiV3Key())

                // 根据上面设置的参数构建最终配置对象
                .build();
    }

    /**
     * 初始化微信小程序支付服务。
     *
     * 微信小程序支付使用微信支付 API v3 的 JSAPI 接口。
     *
     * 官方 SDK 提供了两个相关的服务类：
     *
     * 1. JsapiService
     *    提供基础的 JSAPI 支付接口。
     *
     * 2. JsapiServiceExtension
     *    在基础接口之上提供扩展功能，
     *    可以在完成预下单后直接生成小程序调起支付的参数。
     *
     * 当前项目使用 JsapiServiceExtension，
     * 可以简化 WxPaymentService 中的支付业务代码。
     *
     * 常用方法：
     *
     * prepayWithRequestPayment()
     *     预下单并生成小程序调起支付所需要的参数。
     *
     * queryOrderByOutTradeNo()
     *     根据商户订单号查询微信支付订单。
     *
     * queryOrderById()
     *     根据微信支付交易订单号查询订单。
     *
     * closeOrder()
     *     关闭尚未支付的微信支付订单。
     *
     * @param rsaPublicKeyConfig 微信支付 SDK 基础配置，
     *                           由 Spring 自动注入
     * @return 微信小程序支付服务对象
     */
    // 微信预下单
    @Bean
    public JsapiServiceExtension jsapiServiceExtension(
            RSAPublicKeyConfig rsaPublicKeyConfig) {

        return new JsapiServiceExtension.Builder()

                // 使用前面创建的微信支付公钥模式配置
                .config(rsaPublicKeyConfig)

                // 小程序调起支付使用 RSA 签名算法
                // 官方 SDK 默认也是 RSA，这里显式指定便于理解
                .signType("RSA")

                // 构建微信小程序支付服务实例
                .build();
    }

    /**
     * 初始化微信支付异步回调通知解析器。
     *
     * 用户在小程序完成支付后，
     * 微信支付服务器会向商户预下单时提供的 notifyUrl
     * 发送支付结果通知。
     *
     * 官方 SDK 提供的 NotificationParser 可以完成：
     *
     * 1. 根据 HTTP 请求头以及原始请求体进行签名验证。
     * 2. 使用 API v3 密钥解密通知中的 resource 数据。
     * 3. 将解密后的 JSON 数据反序列化为指定 Java 对象。
     *
     * 例如：
     * 可以将支付成功通知解析为 Transaction 对象。
     *
     * 注意：
     * SDK 解析成功后，业务层仍需要校验：
     * 1. 商户号是否正确。
     * 2. AppID 是否正确。
     * 3. 商户订单号是否存在。
     * 4. 支付金额和币种是否正确。
     * 5. 微信支付交易状态是否为 SUCCESS。
     * 6. 当前订单是否已经处理过，保证幂等性。
     *
     * @param rsaPublicKeyConfig 微信支付公钥模式配置对象
     * @return 微信支付回调通知解析器
     */
    // 处理微信支付异步通知，支付回调验签与解密
    @Bean
    public NotificationParser notificationParser(
            RSAPublicKeyConfig rsaPublicKeyConfig) {

        return new NotificationParser(rsaPublicKeyConfig);
    }
}
