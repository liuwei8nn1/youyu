package com.youyu.framework.mq.config;

import com.youyu.framework.mq.core.MqBackend;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "youyu.mq")
public class YouYuMqProperties {

    private boolean enabled = true;
    private MqBackend backend = MqBackend.LOG_ONLY;

    private Delay delay = new Delay();
    private Retry retry = new Retry();
    private Dlq dlq = new Dlq();
    private Idempotent idempotent = new Idempotent();

    @Data
    public static class Delay {
        private boolean enabled = true;
        /** 轮询间隔（无到期消息时 sleep 时长，有则立即下一轮） */
        private int pollTimeoutMs = 300;
        /** 每轮每个 ZSet 最多取多少条到期消息 */
        private int batchSize = 500;
        /**
         * Hash 消息体过期缓冲秒数（最小 60）
         * <p>
         * Hash 过期时间 = ZSet score + ttlBufferSeconds（ZSet score = now + delayMillis）。
         * 保证 Hash 永远在 ZSet member 之后才过期，覆盖到期投递 + 偶尔重试 + 服务短暂挂起。
         * 默认 5 天（432000），5 天都没起来的话业务估计都凉了，没必要再占 Redis 内存。
         */
        private int ttlBufferSeconds = 432000; // 5 天
        private int lockTimeoutSeconds = 10;
    }

    @Data
    public static class Retry {
        private boolean enabled = true;
        private int maxAttempts = 5;
        private long initialIntervalMs = 1000;
        private int multiplier = 2;
        private long maxIntervalMs = 60000;
    }

    @Data
    public static class Dlq {
        private boolean enabled = true;
        private String tableName = "yy_mq_dead_letter";
        private int maxStackTraceLength = 4096;
        private int cleanupDays = 30;
    }

    @Data
    public static class Idempotent {
        private boolean enabled = true;
        private int ttlSeconds = 3600;
    }
}