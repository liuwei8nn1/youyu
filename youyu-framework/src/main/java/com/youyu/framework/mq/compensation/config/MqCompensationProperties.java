package com.youyu.framework.mq.compensation.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MQ 消息补偿配置属性
 * <p>
 * 注意：本机制只提供能力 Bean（仓储 / 应用服务 / 可靠生产者 / 定时任务），
 * 不提供任何 HTTP 入口；需要管理页面时由业务自己写 Controller 注入这些 Bean。
 * <p>
 * 配置示例：
 * <pre>
 * mq:
 *   compensation:
 *     enabled: true                       # 总开关（默认 true）
 *     table-name: yy_mq_message_compensation
 *     max-retry-count: 3
 *     retry-interval-seconds: 60
 *     batch-size: 100
 *     processing-timeout-seconds: 300    # "处理中"记录的超时回收阈值
 *     schedule:
 *       enabled: false                    # 内置定时任务（默认 false，需显式开 true）
 *       fixed-rate-ms: 60000
 *       initial-delay-ms: 10000
 *       lock-lease-seconds: 300
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "youyu.mq.compensation")
public class MqCompensationProperties {

    /** 是否启用 MQ 补偿机制（默认 true，关闭后 Repository/Service/Producer 均不装配） */
    private boolean enabled = true;

    /** 表名（默认 yy_mq_message_compensation） */
    private String tableName = "yy_mq_message_compensation";

    /** 最大重试次数（默认3次） */
    private int maxRetryCount = 3;

    /** 重试间隔基准值（秒，默认60秒），第 n 次重试间隔为 base * 2^(n-1) */
    private int retryIntervalSeconds = 60;

    /** 每次批量处理的记录数（默认100条） */
    private int batchSize = 100;

    /**
     * "处理中"（status=1）记录的超时回收阈值（秒，默认300秒）
     * <p>
     * 补偿任务取走记录后会先置为"处理中"，若此期间进程崩溃/重启，
     * 记录会永久停留在 status=1。超过该阈值的记录会被重新纳入扫描范围。
     * 设为 0 或负数表示不回收。
     */
    private int processingTimeoutSeconds = 300;

    /**
     * 严格模式（{@code sendStrict}）预写记录的宽限期（秒，默认 5）
     * <p>
     * 预写记录的 next_retry_time = 事务提交时刻 + 本值，而补偿任务的扫描条件是
     * {@code status=0 AND next_retry_time <= now}——宽限期内扫描器天然不会接管，
     * 给业务线程"提交后立即发送并删除记录"留出窗口。
     * 正确性由逐条 CAS 抢占兜底（谁抢到谁发），宽限期只减少无谓竞争，不是防重的依据。
     */
    private int strictGraceSeconds = 5;

    /** 定时补偿任务配置 */
    private Schedule schedule = new Schedule();

    /**
     * 定时补偿任务配置
     * <p>
     * 说明：fixed-rate-ms / initial-delay-ms 是 {@link com.youyu.framework.mq.compensation.infrastructure.task.MqCompensationTask#executeCompensation()}
     * 通过 {@code @Scheduled} 占位符直接从 Environment 读取的，因此必须使用配置 key 原值（不能用 SpEL 计算）。
     * 下面对应的两个 Java 字段不会被代码读取，仅作为默认值的文档存在，与占位符的默认值保持一致。
     */
    @Data
    public static class Schedule {

        /**
         * 是否装配框架内置的定时补偿任务（默认 <b>false</b>）
         * <p>
         * 故意默认关闭：内置任务依赖 {@link com.youyu.framework.cache.lock.DistributedLock}
         * 保证多实例只跑一个，而未引入 Redis 的服务没有这个 Bean，
         * 一旦默认开启就是“每台实例各自重发”的隐藏风险；
         * 同时开启后才会引入 {@code @EnableScheduling}，默认关也避免替业务打开全局调度。
         * <p>
         * 不开启时的等价做法：自己注入 {@code MessageCompensationService.execute()}
         * 交给 XXL-Job 等分布式调度，或写一行 @Scheduled 并自行保证单实例执行。
         */
        private boolean enabled = false;

        /**
         * 补偿任务执行间隔（毫秒，默认 60000）
         * <p>
         * 由 {@link com.youyu.framework.mq.compensation.infrastructure.task.MqCompensationTask#executeCompensation()}
         * 的 {@code @Scheduled(fixedRateString = "${youyu.mq.compensation.schedule.fixed-rate-ms:60000}")} 直接读取；
         * 本字段仅作为默认值的文档存在，改默认值时两处要一起改。
         */
        private long fixedRateMs = 60_000L;

        /**
         * 应用启动后首次执行的延迟（毫秒，默认 10000，避开启动最高峰）
         * <p>
         * 首轮只是扫描一批记录（batchSize 上限，分布式锁护体），负载很轻，
         * 10 秒足以越过启动最激烈的阶段（连接建立、连接池初始化），不必拖慢积压消息的补发。
         * <p>
         * 由 {@link com.youyu.framework.mq.compensation.infrastructure.task.MqCompensationTask#executeCompensation()}
         * 的 {@code @Scheduled(initialDelayString = "${youyu.mq.compensation.schedule.initial-delay-ms:10000}")} 直接读取；
         * 本字段仅作为默认值的文档存在，改默认值时两处要一起改。
         */
        private long initialDelayMs = 10_000L;

        /**
         * 分布式锁租约时长（秒，默认 <b>0 = 不指定租约，交给 Redisson watchdog 自动续期</b>）
         * <p>
         * &lt;=0（推荐）：单轮耗时多长都不会中途丢锁；进程崩溃或被杀后 watchdog 停止续期，
         * 锁在 Redisson 的 {@code lockWatchdogTimeout}（默认 30s）后自然释放，不会死锁。
         * <p>
         * &gt;0：固定租约，到期立即释放（进程“僵而不死”时占用时长可控），
         * 但必须大于单轮补偿最坏耗时（约 {@code batchSize * 发送超时}），否则其他实例会与你并发。
         */
        private long lockLeaseSeconds = 0L;
    }
}
