package com.youyu.auth.domain.repository;

/**
 * 短信验证码发送端口（领域层）
 * <p>
 * 只表达「把验证码发到这个手机号」这一动作，不关心渠道实现。
 * 当前只有 Mock 实现（和支付一样不接真实网关）；接入真实短信服务时，
 * 新实现内部调用 {@code youyu-basics} 的 {@code NotificationServiceApi(SMS)}，
 * auth 不直连运营商 SDK。
 */
public interface SmsCodeSender {

    /**
     * 发送验证码
     *
     * @param phone 手机号
     * @param code  验证码
     */
    void send(String phone, String code);
}
