package com.youyu.framework.support.threadpool;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.ToDoubleFunction;

/**
 * 动态线程池指标。
 * <p>
 * 只注册 Gauge，按 {@code pool} 标签区分池子；同一个池只绑一次。
 * 指标在 {@code /actuator/prometheus} 暴露，Grafana 直接按 {@code thread_pool_*} 查询。
 * <p>
 * 不使用 Micrometer 的 {@code ExecutorServiceMetrics}，避免和业务自己绑定的
 * {@code executor.*} 指标重名。
 */
@Slf4j
public class DynamicThreadPoolMetrics {

    private final ObjectProvider<MeterRegistry> registryProvider;

    private final Set<String> boundPools = ConcurrentHashMap.newKeySet();

    public DynamicThreadPoolMetrics(ObjectProvider<MeterRegistry> registryProvider) {
        this.registryProvider = registryProvider;
    }

    /**
     * 绑定一个线程池的指标；重复调用无副作用。
     *
     * @param poolName 配置里的池名，作为 {@code pool} 标签
     * @param executor 实际线程池
     */
    public void bind(String poolName, ThreadPoolExecutor executor) {
        if (poolName == null || executor == null || !boundPools.add(poolName)) {
            return;
        }

        MeterRegistry registry = registryProvider.getIfAvailable();
        if (registry == null) {
            // 没有 Actuator 时退化为不采集，下次有 registry 时再试
            boundPools.remove(poolName);
            log.debug("[thread-pool] MeterRegistry 不可用，跳过 [{}] 指标绑定", poolName);
            return;
        }

        gauge(registry, "thread.pool.core.size", "核心线程数", poolName, executor,
                ThreadPoolExecutor::getCorePoolSize);
        gauge(registry, "thread.pool.max.size", "最大线程数", poolName, executor,
                ThreadPoolExecutor::getMaximumPoolSize);
        gauge(registry, "thread.pool.size", "当前线程数", poolName, executor,
                ThreadPoolExecutor::getPoolSize);
        gauge(registry, "thread.pool.active", "活跃线程数", poolName, executor,
                ThreadPoolExecutor::getActiveCount);
        gauge(registry, "thread.pool.idle", "空闲线程数", poolName, executor,
                e -> e.getPoolSize() - e.getActiveCount());
        gauge(registry, "thread.pool.largest", "历史最大线程数", poolName, executor,
                ThreadPoolExecutor::getLargestPoolSize);
        gauge(registry, "thread.pool.queue.size", "队列积压任务数", poolName, executor,
                e -> e.getQueue().size());
        gauge(registry, "thread.pool.queue.capacity", "队列总容量", poolName, executor,
                e -> e.getQueue().size() + e.getQueue().remainingCapacity());
        gauge(registry, "thread.pool.queue.remaining", "队列剩余容量", poolName, executor,
                e -> e.getQueue().remainingCapacity());
        gauge(registry, "thread.pool.completed", "已完成任务数", poolName, executor,
                ThreadPoolExecutor::getCompletedTaskCount);
        gauge(registry, "thread.pool.task.count", "累计提交任务数", poolName, executor,
                ThreadPoolExecutor::getTaskCount);

        log.info("[thread-pool] 已绑定指标 [{}]，标签 pool={}", "thread.pool.*", poolName);
    }

    private void gauge(MeterRegistry registry,
                       String name,
                       String description,
                       String poolName,
                       ThreadPoolExecutor executor,
                       ToDoubleFunction<ThreadPoolExecutor> valueFunction) {
        Gauge.builder(name, executor, valueFunction)
                .description(description)
                .tag("pool", poolName)
                .register(registry);
    }
}
