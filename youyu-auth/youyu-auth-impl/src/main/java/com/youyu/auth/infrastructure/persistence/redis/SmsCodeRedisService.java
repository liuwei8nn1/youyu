package com.youyu.auth.infrastructure.persistence.redis;

import com.youyu.auth.api.model.AuthRedisKey;
import com.youyu.common.util.NumberUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 短信验证码的 Redis 存取
 * <p>
 * 只管读、写、删；限流策略（冷却 / IP / 日限额）在 {@code SmsCodeApplicationService} 里组合，
 * key 定义在 {@link AuthRedisKey}。
 */
@Slf4j
@Component
public class SmsCodeRedisService {

    /**
     * 保存验证码（覆盖旧码：重新发送后旧码立即失效）
     */
    public void saveCode(String scene, String phone, String code, Duration ttl) {
        RedisUtil.opsForValue().set(AuthRedisKey.calcSmsCodeKey(scene, phone), code, ttl);
    }

    /**
     * 读取验证码，不存在返回 null（视为已过期/未发送）
     */
    public String getCode(String scene, String phone) {
        return RedisUtil.opsForValue().get(AuthRedisKey.calcSmsCodeKey(scene, phone));
    }

    /**
     * 删除验证码（校验成功即消费，保证一次性）
     */
    public void deleteCode(String scene, String phone) {
        RedisUtil.template().delete(AuthRedisKey.calcSmsCodeKey(scene, phone));
    }

    /**
     * 释放发送冷却。
     * <p>
     * 只在「码已生成但下发失败」时调用：否则用户会因为一次渠道故障被自己的冷却锁 60 秒。
     */
    public void releaseCooldown(String scene, String phone) {
        RedisUtil.template().delete(AuthRedisKey.calcSmsCooldownKey(scene, phone));
    }

    /**
     * 当前失败次数（不存在视为 0）
     */
    public int failCount(String scene, String phone) {
        String val = RedisUtil.opsForValue().get(AuthRedisKey.calcSmsFailKey(scene, phone));
        return NumberUtil.getInt(val, 0);
    }

    /**
     * 校验失败计数 +1（窗口内累加，首次失败时写入 TTL）
     *
     * @return 累加后的失败次数
     */
    public long incrFail(String scene, String phone, Duration window) {
        return RedisUtil.incrWithTtl(AuthRedisKey.calcSmsFailKey(scene, phone), window);
    }

    /**
     * 清空失败计数（校验成功后调用）
     */
    public void resetFail(String scene, String phone) {
        RedisUtil.template().delete(AuthRedisKey.calcSmsFailKey(scene, phone));
    }
}
