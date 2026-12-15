package com.tang.missu.core.wxConfig;

import lombok.Data;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.NotBlank;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "wx-pay") // 会将该前缀下的配置统一绑定到 Java 对象，不用每一个@Value
public class WxPayProperties {
    // 小程序 AppID
    @NotBlank(message = "微信小程序 AppID不能为空")
    private String appId;

    // 微信支付商户号
    @NotBlank(message = "微信支付商户号不能为空")
    private String merchantId;

    // 商户 API 证书序列号
    @NotBlank(message = "商户 API 证书序列号不能为空")
    private String merchantSerialNumber;

    // 商户私钥路径
    @NotBlank(message = "商户 API 私钥文件路径不能为空")
    private String privateKeyPath;

    // API v3 密钥
    @NotBlank(message = "API v3 密钥不能为空")
    private String apiV3Key;

    // 微信支付公钥 ID
    @NotBlank(message = "微信支付公钥 ID不能为空")
    private String publicKeyId;

    // 微信支付公钥路径
    @NotBlank(message = "微信支付公钥文件路径不能为空")
    private String publicKeyPath;

    // 支付结果通知地址
    @NotBlank(message = "微信支付回调地址不能为空")
    private String notifyUrl;
}
