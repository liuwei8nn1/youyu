package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.concurrent.TimeUnit;

/**
 * 幂等拦截器 —— Redis SETNX
 * <p>
 * Key 格式：yy:mq:idempotent:{backend}:{topic}:{messageId}
 * TTL 由配置决定，默认 1 小时。
 */
public class IdempotentInterceptor {

    private static final Logger log = LoggerFactory.getLogger(IdempotentInterceptor.class);

    private final StringRedisTemplate stringRedisTemplate;
    private final YouYuMqProperties properties;
    private final MqBackend backend;

    public IdempotentInterceptor(StringRedisTemplate stringRedisTemplate,
                                 YouYuMqProperties properties,
                                 MqBackend backend) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.properties = properties;
        this.backend = backend;
    }

    /**
     * 检查并标记该消息是否已消费过
     * @return true=可以继续消费（首次），false=已消费（幂等命中，应跳过）
     */
    public boolean tryConsume(YouYuMqMessage message) {
        String key = RedisKeys.calcMqIdempotentKey(backend.name().toLowerCase(),
                message.topic(), message.messageId());
        try {
            Boolean ok = stringRedisTemplate.opsForValue()
                    .setIfAbsent(key, "1", properties.getIdempotent().getTtlSeconds(), TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(ok)) {
                return true;
            }
            log.debug("幂等拦截命中，跳过消息：topic={}, msgId={}", message.topic(), message.messageId());
            return false;
        } catch (Exception e) {
            // Redis 不可用：降级放行（进业务 Handler），不能因为幂等检查挂掉就阻塞整个消费链路。
            // 代价是极端情况下可能重复消费，由业务层自己做幂等兜底。
            log.warn("幂等检查 Redis 不可用，降级放行消息：topic={}, msgId={}", message.topic(), message.messageId(), e);
            return true;
        }
    }
}
