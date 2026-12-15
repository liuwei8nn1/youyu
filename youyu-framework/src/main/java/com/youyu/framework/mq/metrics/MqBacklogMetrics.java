package com.youyu.framework.mq.metrics;

import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationAdminRepository;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterRecord;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * MQ 链路积压指标（补偿表 + 死信表的行数 Gauge）
 * <p>
 * 指标口径（Prometheus 名）：
 * <ul>
 *   <li>{@code yy_mq_compensation_pending} — 补偿表待处理（status=0）行数，按 {@code spring.application.name} 隔离；</li>
 *   <li>{@code yy_mq_dead_letter} — 死信表当前行数（各状态合计），按服务名隔离。</li>
 * </ul>
 * 刷新方式：Gauge 只读内存 {@link AtomicLong}（scrape 线程零 IO），
 * 由内部单线程守护任务每 {@link #REFRESH_INTERVAL_SECONDS} 秒查一次库刷新。
 * 三个 Gauge 始终注册（仓储未装配或表未建时值为 0，不必区分「没有积压」和「没有能力」）。
 * <p>
 * 由 starter 的 {@code YouYuMqAutoConfiguration} 装配，Micrometer 自动绑定所有
 * {@link MeterBinder} Bean；未装配 Actuator 时 {@code bindTo} 不会被调用，查询也不会启动。
 */
@Slf4j
public class MqBacklogMetrics implements MeterBinder {

    /** 刷新间隔（秒） */
    static final long REFRESH_INTERVAL_SECONDS = 15;

    private final ObjectProvider<MessageCompensationAdminRepository> compensationRepoProvider;
    private final ObjectProvider<DeadLetterRepository> deadLetterRepoProvider;
    private final String serviceName;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "mq-backlog-metrics");
        t.setDaemon(true);
        return t;
    });

    private final AtomicLong compensationPending = new AtomicLong();
    private final AtomicLong deadLetterTotal = new AtomicLong();
    private final AtomicLong deadLetterPending = new AtomicLong();
    private volatile MeterRegistry registry;
    /** 首次查询失败打过 WARN 后降为 DEBUG，避免表未建时每 15s 刷一次堆栈 */
    private final AtomicBoolean compensationFailureLogged = new AtomicBoolean(false);
    private final AtomicBoolean deadLetterFailureLogged = new AtomicBoolean(false);

    public MqBacklogMetrics(ObjectProvider<MessageCompensationAdminRepository> compensationRepoProvider,
                            ObjectProvider<DeadLetterRepository> deadLetterRepoProvider,
                            String serviceName) {
        this.compensationRepoProvider = compensationRepoProvider;
        this.deadLetterRepoProvider = deadLetterRepoProvider;
        this.serviceName = serviceName;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("yy.mq.compensation.pending", compensationPending, AtomicLong::get)
                .description("MQ 补偿表待处理记录数（status=0，按服务隔离）")
                .register(registry);
        Gauge.builder("yy.mq.dead.letter.total", deadLetterTotal, AtomicLong::get)
                .description("MQ 死信表当前记录数（各状态合计，按服务隔离）")
                .register(registry);
        Gauge.builder("yy.mq.dead.letter.pending", deadLetterPending, AtomicLong::get)
                .description("MQ 待处理死信数（按服务隔离）")
                .register(registry);
        if (this.registry != null) return;
        this.registry = registry;
        scheduler.scheduleWithFixedDelay(this::refresh,
                REFRESH_INTERVAL_SECONDS, REFRESH_INTERVAL_SECONDS, TimeUnit.SECONDS);
        log.info("[mq-metrics] 补偿/死信积压指标已绑定，刷新间隔 {}s，service={}",
                REFRESH_INTERVAL_SECONDS, serviceName);
    }

    public void deadLetterSaveFailed() {
        increment("yy.mq.dead.letter.save.fail");
    }

    public void delayedDeliveryFailed(String reason) {
        increment("yy.mq.delayed.delivery.fail", "reason", reason);
    }

    private void increment(String name, String... tags) {
        if (registry == null) return;
        try {
            registry.counter(name, tags).increment();
        } catch (RuntimeException e) {
            log.warn("[mq-metrics] 记录指标失败，name={}", name, e);
        }
    }

    /** 两张表独立刷新，查询失败时保留上次值。 */
    void refresh() {
        try {
            MessageCompensationAdminRepository compRepo = compensationRepoProvider.getIfAvailable();
            if (compRepo != null) {
                compensationPending.set(compRepo.statsByService(serviceName).pending());
                compensationFailureLogged.set(false);
            }
        } catch (Exception e) {
            increment("yy.mq.metrics.refresh.fail", "source", "compensation");
            logFailure("补偿表统计查询失败", compensationFailureLogged, e);
        }
        try {
            DeadLetterRepository dlqRepo = deadLetterRepoProvider.getIfAvailable();
            if (dlqRepo != null) {
                var counts = dlqRepo.countByStatus(serviceName);
                deadLetterTotal.set(counts.values().stream().mapToLong(Long::longValue).sum());
                deadLetterPending.set(counts.getOrDefault(DeadLetterRecord.STATUS_PENDING, 0L));
                deadLetterFailureLogged.set(false);
            }
        } catch (Exception e) {
            increment("yy.mq.metrics.refresh.fail", "source", "dead_letter");
            logFailure("死信表统计查询失败", deadLetterFailureLogged, e);
        }
    }

    private void logFailure(String what, AtomicBoolean alreadyLogged, Exception e) {
        if (alreadyLogged.compareAndSet(false, true)) {
            log.warn("[mq-metrics] {}，保留上次值（后续同类失败降为 DEBUG）", what, e);
        } else {
            log.debug("[mq-metrics] {}：{}", what, e.getMessage());
        }
    }

    /** 上下文关闭时停掉刷新线程（显式注解，不依赖 Spring 对非 public close() 的推断） */
    @PreDestroy
    void close() {
        scheduler.shutdownNow();
    }
}
