package com.youyu.framework.mq.config;

import com.youyu.framework.mq.core.MqBackend;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MQ 组件配置（{@code youyu.mq.*}）。
 * <p>
 * 配置项全集见 docs/框架组件/MQ组件技术实现.md 的「配置项表」。
 */
@Data
@ConfigurationProperties(prefix = "youyu.mq")
public class YouYuMqProperties {

    /** MQ 组件总开关（false 时不装配任何 Producer/Consumer Adapter 与增强器） */
    private boolean enabled = true;
    /** 消息后端：rocketmq（真实 Broker）/ redis_stream（本地 Redis Stream 全链路）/ log_only（默认，纯日志零依赖） */
    private MqBackend backend = MqBackend.LOG_ONLY;

    private Delay delay = new Delay();
    private Retry retry = new Retry();
    private Dlq dlq = new Dlq();
    private Idempotent idempotent = new Idempotent();

    /** 延时消息（Redis ZSet 调度）配置 */
    @Data
    public static class Delay {
        /** 延时消息总开关（false 时延时消息直接降级为立即投递） */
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
        /** 延时调度器的分布式锁超时秒数（防止某实例持锁后假死导致到期消息不再投递） */
        private int lockTimeoutSeconds = 10;
        /**
         * 投递失败多少次后落死信快照（复用 {@code yy_mq_dead_letter}，source_type=DELIVERY）。
         * <p>
         * 投递失败采用指数退避重试（见 {@code deliveryRetry*}），默认 10 次累计约 5 分钟；
         * 达到阈值后把消息体落库供运维查看 / 重放，重试成功后自动物理删除该快照。0 表示关闭落库。
         */
        private int deliveryFailThreshold = 10;
        /** 投递失败重试初始间隔毫秒数（指数退避） */
        private long deliveryRetryInitialMs = 1000;
        /** 投递失败重试间隔倍数 */
        private int deliveryRetryMultiplier = 2;
        /** 投递失败重试间隔上限毫秒数 */
        private long deliveryRetryMaxMs = 60000;
    }

    /** 消费重试（框架 RetryEnhancer）配置 */
    @Data
    public static class Retry {
        /** 框架重试总开关（false 则消费失败直接走非重试分支） */
        private boolean enabled = true;
        /** 最大重试次数（超过后进死信表） */
        private int maxAttempts = 5;
        /** 首次重试间隔毫秒数 */
        private long initialIntervalMs = 1000;
        /** 重试间隔倍数（指数退避） */
        private int multiplier = 2;
        /** 重试间隔上限毫秒数 */
        private long maxIntervalMs = 60000;
    }

    /** 死信表（yy_mq_dead_letter）配置 */
    @Data
    public static class Dlq {
        /** 死信表写入开关（关闭后 RETRY_AND_DLQ 无法保存死信，交由底层重投） */
        private boolean enabled = true;
        /** 死信表表名 */
        private String tableName = "yy_mq_dead_letter";
        /** 死信堆栈截断长度（字符数，防止异常堆栈过长撑爆行） */
        private int maxStackTraceLength = 4096;
    }

    /** 消费端幂等（Redis Lua）配置 */
    @Data
    public static class Idempotent {
        /** 幂等检查开关 */
        private boolean enabled = true;
        /** 消费进程中断时，等待占位过期再允许重投。应高于单条正常处理耗时。 */
        private int processingTtlSeconds = 120;
        /** 已完成消息的去重秒数 */
        private int ttlSeconds = 3600;
    }
}