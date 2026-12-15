package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.model.AuthRedisKey;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.repository.SmsCodeSender;
import com.youyu.auth.infrastructure.persistence.config.SmsCodeConfig;
import com.youyu.auth.infrastructure.persistence.redis.SmsCodeRedisService;
import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.cache.redis.RedisRateLimiter;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.concurrent.ThreadLocalRandom;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 短信验证码应用服务
 * <p>
 * 发送侧三层限流（顺序从「挡脚本」到「挡用户」），校验侧管错误次数：
 * <ol>
 *   <li><b>IP 小时窗口</b>：先挡住换手机号刷短信的脚本，顺带保护短信成本；</li>
 *   <li><b>同号冷却</b>：60 秒一条，失败返回 429 + {@code ext.retryAfterSeconds}，前端做倒计时；</li>
 *   <li><b>同号日限额</b>：每天 N 条，零点自动重置（{@link RedisRateLimiter.DailyRateLimiter}）。</li>
 * </ol>
 * 三条都是「速率」，用真实 HTTP 429；校验失败次数是「资格」，用业务码（HTTP 200）——
 * 客户端等多久都没用，得重新获取或换个号，429 的「退避重试」语义在这里是错的。
 * <p>
 * 外层用 {@code task} 形式包住内层，内层抛异常时外层计数自动 -1，
 * 所以「被冷却挡住」不会白白消耗 IP 额度和日限额。
 */
@Slf4j
@Service
public class SmsCodeApplicationService {

    /**
     * 当前只有「手机验证码登录」这一个场景在用。
     * <p>
     * 用户名 + 密码登录<b>不走这里</b>，也不需要验证码；找回密码会复用同一套码，
     * 到时把 scene 改成 {@code AuthRedisKey} 里对应的值即可（key 结构已带 scene 维度，
     * 不同场景的码互不通用）。
     */
    private static final String SCENE = AuthRedisKey.SMS_SCENE_LOGIN;

    private static final int CODE_BOUND = 1_000_000;

    @Resource
    private SmsCodeConfig smsCodeConfig;
    @Resource
    private SmsCodeRedisService smsCodeRedisService;
    @Resource
    private SmsCodeSender smsCodeSender;

    /** 同号日限额：按天 key，零点自然重置 */
    private final RedisRateLimiter.DailyRateLimiter dailyLimiter =
            new RedisRateLimiter.DailyRateLimiter(RedisKeys.RATE_LIMIT_PREFIX + ":sms:daily:");

    /**
     * 发送验证码
     *
     * @param phone    手机号
     * @param clientIp 客户端 IP（网关注入，已解析真实 IP）
     * @return 距离下次可发送的秒数（前端据此立刻开始倒计时，不必等被挡才倒计时）
     */
    public int sendCode(String phone, String clientIp) {
        if (!smsCodeConfig.isEnabled()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_SMS_DISABLED);
        }

        RedisRateLimiter.assertFreqValid(
                RedisKeys.RATE_LIMIT_PREFIX + ":sms:ip:" + clientIp,
                smsCodeConfig.getIpMax(),
                (int) smsCodeConfig.getIpWindow().toSeconds(),
                () -> {
                    RedisRateLimiter.assertFreqValid(
                            AuthRedisKey.calcSmsCooldownKey(SCENE, phone),
                            smsCodeConfig.getCooldown().toMillis(),
                            AuthI18nKey.AUTH_SMS_SEND_TOO_FREQUENT);
                    return dailyLimiter.safeExec(SCENE + AuthRedisKey.SPLIT + phone,
                            smsCodeConfig.getDailyMax(), sent -> sent, () -> doSend(phone));
                });

        return (int) smsCodeConfig.getCooldown().toSeconds();
    }

    /**
     * 校验验证码
     * <p>
     * 校验成功即删除（一次性）；错误次数达到阈值时把码一并作废，必须重新获取。
     * 全部走 {@link com.youyu.common.exception.BusinessFaultException}（业务码 + HTTP 200），不计入 429。
     *
     * @param phone 手机号
     * @param code  用户提交的验证码
     */
    public void verifyCode(String phone, String code) {
        int failLimit = smsCodeConfig.getFailLimit();
        long failWindowMinutes = smsCodeConfig.getFailWindow().toMinutes();

        // 先判锁定：否则用户在被锁期间试对码会直接通过，等于锁没生效
        if (smsCodeRedisService.failCount(SCENE, phone) >= failLimit) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_SMS_CODE_LOCKED,  failWindowMinutes);
        }

        String expected = smsCodeRedisService.getCode(SCENE, phone);
        AssertBusiness.assertNotNullWithCode(expected, GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_SMS_CODE_EXPIRED);
        if (!expected.equals(code)) {
            long fails = smsCodeRedisService.incrFail(SCENE, phone, smsCodeConfig.getFailWindow());
            if (fails >= failLimit) {
                // 达到阈值：码作废，避免攻击者拿同一个码继续穷举
                smsCodeRedisService.deleteCode(SCENE, phone);
                throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_SMS_CODE_LOCKED,  failWindowMinutes);
            }
            throw BusinessFaultException.of(AuthI18nKey.AUTH_SMS_CODE_INVALID);
        }

        smsCodeRedisService.deleteCode(SCENE, phone);
        smsCodeRedisService.resetFail(SCENE, phone);
    }

    /**
     * 生成并下发验证码。
     *
     * @return 恒为 true（作为 {@code successTester} 的输入），下发失败会抛异常触发额度回滚
     */
    private boolean doSend(String phone) {
        String code = generateCode();
        smsCodeRedisService.saveCode(SCENE, phone, code, smsCodeConfig.getCodeTtl());
        try {
            smsCodeSender.send(phone, code);
            return true;
        } catch (RuntimeException e) {
            // 下发失败：清掉刚存的码并释放冷却，让用户可以立刻重试，而不是被自己的失败锁 60 秒
            smsCodeRedisService.deleteCode(SCENE, phone);
            smsCodeRedisService.releaseCooldown(SCENE, phone);
            log.warn("验证码下发失败，已释放冷却: {}", e.getMessage());
            throw e;
        }
    }

    /**
     * 生成 6 位数字验证码；配了 mock-fixed-code 时用固定值（仅联调/自动化）。
     */
    private String generateCode() {
        String fixed = smsCodeConfig.getMockFixedCode();
        if (fixed != null && !fixed.isBlank()) {
            return fixed;
        }
        return String.format("%06d", ThreadLocalRandom.current().nextInt(CODE_BOUND));
    }
}
