package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.YouYuMqMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** 单条消息按应用、消费组去重。处理中只占位，业务成功或可靠移交后才标记完成。 */
@Slf4j
public class IdempotentInterceptor {
    private static final DefaultRedisScript<Long> CLAIM = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if value == 'done' then return 0 end
            if value then return -1 end
            redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
            return 1
            """, Long.class);
    // 只允许本次持有者修改占位，防止超时回调覆盖新一轮消费。
    private static final DefaultRedisScript<Long> FINISH = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            if ARGV[2] == 'release' then return redis.call('DEL', KEYS[1]) end
            redis.call('SET', KEYS[1], 'done', 'EX', ARGV[2])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final YouYuMqProperties properties;
    private final String application;

    public IdempotentInterceptor(StringRedisTemplate redis, YouYuMqProperties properties, String application) {
        this.redis = redis;
        this.properties = properties;
        this.application = application;
    }

    public record Claim(String key, String owner, boolean completed) {
        public static final Claim BYPASS = new Claim(null, null, false);
    }

    public Claim claim(YouYuMqMessage message, String group) {
        if (!properties.getIdempotent().isEnabled()) {
            return Claim.BYPASS;
        }
        String key = RedisKeys.calcMqIdempotentKey(properties.getBackend().name().toLowerCase(Locale.ROOT),
                application + "_" + group, message.topic(), message.messageId());
        String owner = UUID.randomUUID().toString();
        Long result;
        try {
            result = redis.execute(CLAIM, List.of(key), owner, String.valueOf(properties.getIdempotent().getProcessingTtlSeconds()));
        } catch (RuntimeException e) {
            // Redis 故障时保留业务幂等兜底。
            log.warn("MQ 幂等检查不可用，降级放行，key={}", key, e);
            return Claim.BYPASS;
        }
        if (result == null || result < 0) {
            throw new IllegalStateException("消息仍在处理中，等待底层重投，key=" + key);
        }
        return new Claim(key, owner, result == 0);
    }

    public void finish(Claim claim, boolean completed) {
        if (claim == Claim.BYPASS || claim.completed()) {
            return;
        }
        try {
            String action = completed ? String.valueOf(properties.getIdempotent().getTtlSeconds()) : "release";
            Long updated = redis.execute(FINISH, List.of(claim.key()), claim.owner(), action);
            if (!Long.valueOf(1).equals(updated)) {
                log.warn("MQ 幂等占位已过期，key={}", claim.key());
            }
        } catch (RuntimeException e) {
            log.warn("MQ 幂等状态更新失败，等待占位过期，key={}", claim.key(), e);
        }
    }
}
