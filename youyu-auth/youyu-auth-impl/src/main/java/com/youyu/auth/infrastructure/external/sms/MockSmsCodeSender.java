package com.youyu.auth.infrastructure.external.sms;

import com.youyu.auth.domain.repository.SmsCodeSender;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 模拟短信网关
 * <p>
 * 和 {@code MockPaymentGateway} 同一思路：不接真实渠道，验证码只打印到服务端日志，
 * 「发出去」永远是成功的。联调时从日志里拿码。
 * <p>
 * 需要固定码做自动化时配 {@code youyu.auth.sms.mock-fixed-code}（生成逻辑在
 * {@code SmsCodeApplicationService}），本类只管发送、不决定内容。
 */
@Slf4j
@Component
public class MockSmsCodeSender implements SmsCodeSender {

    /** 渠道标识，与真实网关实现区分 */
    public static final String CHANNEL = "MOCK";

    @Override
    public void send(String phone, String code) {
        log.info("[{}] 短信验证码 phone={} code={}", CHANNEL, mask(phone), code);
    }

    /**
     * 日志里手机号脱敏：只留前 3 后 4，避免日志系统成为个人信息泄露点。
     */
    private static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return "***";
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
