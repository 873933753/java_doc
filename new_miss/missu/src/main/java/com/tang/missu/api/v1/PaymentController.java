package com.tang.missu.api.v1;

import com.tang.missu.core.configuration.ExceptionCodeConfiguration;
import com.tang.missu.core.interceptors.ScopeLevel;
import com.tang.missu.exception.http.ServerErrorException;
import com.tang.missu.lib.WxNotify;
import com.tang.missu.service.WxPaymentNotifyService;
import com.tang.missu.service.WxPaymentService;

import com.wechat.pay.java.core.exception.ValidationException;
import com.wechat.pay.java.service.payments.model.Transaction;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.constraints.Positive;
import java.util.Map;

@Slf4j
@RequestMapping("payment")
@RestController
@Validated
public class PaymentController {

    @Autowired
    private WxPaymentService  wxPaymentService;

    @Autowired
    private WxPaymentNotifyService wxPaymentNotifyService;

    @Autowired
    private ExceptionCodeConfiguration exceptionCodeConfiguration;

    @Autowired
    private WxNotify wxNotify;

    /* 返回拉起支付的信息给前端
    *  后端去调用微信的服务器
    * */
    @PostMapping("/pay/order/{id}")
    @ScopeLevel
    public Map<String, String> preWxOrder(@PathVariable(name = "id") @Positive Long oid) {
        return this.wxPaymentService.preOrder(oid);
    }

    /* 接收微信回调的地址 */
    /**
     * 微信支付结果异步通知
     *
     * 当用户完成支付后，微信支付服务器会主动调用该接口。
     *
     * 注意：
     * 1. 该接口不能要求小程序用户登录。
     * 2. 微信支付服务器不会携带本项目的用户 Token。
     * 3. 请求的真实性通过微信支付签名验证。
     * 4. 必须保留原始请求体，避免验签失败。
     * 5. 支付通知可能重复发送，业务层需要保证幂等性。
     */
    @PostMapping("/wx/notify")
    public ResponseEntity<Void> payCallback(HttpServletRequest request) {
        try {
            // 1. 验签、解密微信支付通知
            Transaction transaction = this.wxNotify.parseNotify(request);
            // 2. 处理本地订单业务
            this.wxPaymentNotifyService.processPayNotify(transaction);
            // 3. 通知微信支付服务器处理成功
            return ResponseEntity.noContent().build();

        } catch (ValidationException e) {
            // 微信支付签名验证失败
            log.warn("微信支付回调验签失败，错误码：50030");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        } catch (ServerErrorException e) {
            // 获取项目自定义错误码
            Integer code = e.getCode();
            // 从 exception-code.properties 中获取错误信息
            String message = this.exceptionCodeConfiguration.getMessage(code);
            log.error("微信支付回调业务处理失败，错误码：{}，错误信息：{}",code, message);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        } catch (Exception e) {
            // 其他未预料的异常
            log.error("微信支付回调发生未知异常，异常类型：{}",e.getClass().getSimpleName());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }




}



