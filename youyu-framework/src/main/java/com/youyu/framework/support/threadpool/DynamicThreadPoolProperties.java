package com.youyu.framework.support.threadpool;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 动态线程池配置。
 * <p>
 * 框架只负责「按配置注册 Bean + 配置变更时调参」；业务用不用、用哪个池由业务自己决定。
 * 没有配置 {@code pools} 时不会注册任何 Bean，零开销。
 * <p>
 * 配置示例：
 * <pre>{@code
 * youyu:
 *   thread-pool:
 *     enabled: true
 *     pools:
 *       report:                 # Bean 名 reportExecutor
 *         core-size: 4
 *         max-size: 16
 *         queue-capacity: 200   # 仅启动时生效，运行时不可改
 *         keep-alive-seconds: 60
 *         await-termination-seconds: 10
 *         rejected-execution-policy: caller-runs
 * }</pre>
 * <p>
 * 约定：
 * <ul>
 *   <li>池名 {@code report} 对应 Bean 名 {@code reportExecutor}（已带 Executor 后缀则不重复追加）</li>
 *   <li>业务可以自己用 {@code @Bean} 声明同名线程池，框架检测到后不会重复注册，只负责后续调参</li>
 *   <li>队列容量固定：JDK 队列容量不可变，运行期改这个值只告警、不生效</li>
 * </ul>
 */
@Data
@ConfigurationProperties(prefix = "youyu.thread-pool")
public class DynamicThreadPoolProperties {

    /** 总开关，默认开启；关闭后不注册任何线程池、不监听配置变更。 */
    private boolean enabled = true;

    /** key 为池名，例如 report；对应 Bean 名 reportExecutor。 */
    private Map<String, PoolConfig> pools = new LinkedHashMap<>();

    @Data
    public static class PoolConfig {

        /** 核心线程数，最小 1。 */
        private int coreSize = 2;

        /** 最大线程数，小于 coreSize 时自动抬到 coreSize。 */
        private int maxSize = 8;

        /** 队列容量，0 表示 SynchronousQueue；仅启动时生效，运行期不可改。 */
        private int queueCapacity = 200;

        /** 空闲线程存活秒数，最小 0。 */
        private int keepAliveSeconds = 60;

        /** 停机时等待在途任务的秒数，默认 10；仅启动生效。 */
        private int awaitTerminationSeconds = 10;

        /** 是否设为首选 Bean，只影响按类型注入；{@code @Async} 默认执行器由 Boot 的 AsyncConfigurer 决定。 */
        private boolean primary = false;

        /** 拒绝策略，默认 {@link RejectedExecutionPolicy#CALLER_RUNS}；仅启动生效。 */
        private RejectedExecutionPolicy rejectedExecutionPolicy = RejectedExecutionPolicy.CALLER_RUNS;
    }

    /** 线程池拒绝策略，对应 JDK 的四种实现。 */
    public enum RejectedExecutionPolicy {

        /** 直接抛 RejectedExecutionException。 */
        ABORT,

        /** 由调用线程执行，形成背压。 */
        CALLER_RUNS,

        /** 静默丢弃新任务。 */
        DISCARD,

        /** 丢弃队列中最老的任务，再重试提交。 */
        DISCARD_OLDEST
    }
}
