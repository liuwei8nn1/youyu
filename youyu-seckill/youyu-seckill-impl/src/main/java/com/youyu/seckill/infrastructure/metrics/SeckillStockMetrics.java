package com.youyu.seckill.infrastructure.metrics;

import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.domain.service.SeckillStockDomainService;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 秒杀库存/活动指标（Gauge 刷新器）
 * <p>
 * 指标口径（Prometheus 名）：
 * <ul>
 *   <li>{@code seckill_stock_remaining{productId,activityId}} — 活动剩余配额（读 Redis 库存键）；</li>
 *   <li>{@code seckill_activity_active} — 进行中活动数（startTime ≤ now &lt; endTime）。</li>
 * </ul>
 * <p>
 * 刷新模式：内部守护任务每 {@link #REFRESH_INTERVAL_SECONDS} 秒执行一次
 * 活动列表查询（1 次 DB）+ 批量库存查询（1 次 Redis MGET），结果写入内存 map；
 * Gauge 只引用 map 值，<b>scrape 线程不做任何 IO</b>。
 * 活动结束（或重建导致 activityId 变化）后删除对应 Gauge，避免残留过期指标。
 */
@Slf4j
@Component
public class SeckillStockMetrics {

    /** 刷新间隔（秒） */
    static final long REFRESH_INTERVAL_SECONDS = 10;
    /**
     * 活动列表查询条数上限。
     * <p>
     * {@code listPublic} 内部会再夹到 50（C 端列表页口径），所以这里写 50 与实现一致；
     * 超过 50 个未结束活动时指标只覆盖最近开始的 50 个，个人项目可接受。
     */
    private static final int ACTIVITY_LIMIT = 50;

    private final SeckillActivityRepository activityRepository;
    private final SeckillStockDomainService stockDomainService;
    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    /** productId → 剩余配额（定时从 Redis 刷新，Gauge 只读这里） */
    private final Map<Long, AtomicLong> remainingByProduct = new ConcurrentHashMap<>();
    /** productId → 当前注册 Gauge 用的 activityId（活动重建后据此换绑/清理旧 Gauge） */
    private final Map<Long, Long> registeredActivityByProduct = new ConcurrentHashMap<>();
    /** 进行中活动数 */
    private final AtomicLong activeActivities = new AtomicLong();

    private ScheduledExecutorService scheduler;

    public SeckillStockMetrics(SeckillActivityRepository activityRepository,
                               SeckillStockDomainService stockDomainService,
                               ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.activityRepository = activityRepository;
        this.stockDomainService = stockDomainService;
        this.meterRegistryProvider = meterRegistryProvider;
    }

    @PostConstruct
    void start() {
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry == null) {
            log.debug("[seckill-metrics] MeterRegistry 不可用，秒杀库存指标不采集");
            return;
        }
        Gauge.builder("seckill.activity.active", activeActivities, AtomicLong::get)
                .description("进行中的秒杀活动数")
                .register(registry);

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "seckill-stock-metrics");
            t.setDaemon(true);
            return t;
        });
        // 启动即刷一轮，让面板不用等第一个间隔
        scheduler.scheduleWithFixedDelay(this::refreshSafely,
                0, REFRESH_INTERVAL_SECONDS, TimeUnit.SECONDS);
        log.info("[seckill-metrics] 库存/活动指标已启动，刷新间隔 {}s", REFRESH_INTERVAL_SECONDS);
    }

    @PreDestroy
    void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
    }

    /** 查询失败只打 WARN 保留上次值，不能让调度任务静默死掉 */
    private void refreshSafely() {
        try {
            refresh();
        } catch (Exception e) {
            log.warn("[seckill-metrics] 指标刷新失败，保留上次值", e);
        }
    }

    private void refresh() {
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        List<SeckillActivity> activities = activityRepository.listPublic(now, ACTIVITY_LIMIT);

        // 进行中 = 已开始且未结束（listPublic 还包含未开始的，要过滤掉）
        long active = activities.stream()
                .filter(a -> !a.getStartTime().isAfter(now) && a.getEndTime().isAfter(now))
                .count();
        activeActivities.set(active);

        if (activities.isEmpty()) {
            clearAllGauges(registry);
            return;
        }

        // 一次 MGET 拿全部剩余配额（未预热的商品键不在结果里，按 0 展示）
        Map<Long, Long> stocks = stockDomainService.getStocks(
                activities.stream().map(SeckillActivity::getProductId).toList());

        for (SeckillActivity activity : activities) {
            Long productId = activity.getProductId();
            long remaining = stocks.getOrDefault(productId, 0L);

            AtomicLong value = remainingByProduct.computeIfAbsent(productId, id -> new AtomicLong());
            value.set(remaining);

            Long registeredActivityId = registeredActivityByProduct.get(productId);
            if (registeredActivityId == null || !registeredActivityId.equals(activity.getId())) {
                if (registeredActivityId != null) {
                    removeGauge(registry, productId);
                }
                Gauge.builder("seckill.stock.remaining", value, AtomicLong::get)
                        .description("秒杀活动剩余配额（定时读 Redis）")
                        .tag("productId", String.valueOf(productId))
                        .tag("activityId", String.valueOf(activity.getId()))
                        .register(registry);
                registeredActivityByProduct.put(productId, activity.getId());
            }
        }

        // 活动已结束：清掉对应的内存值与 Gauge
        for (Long productId : registeredActivityByProduct.keySet().toArray(Long[]::new)) {
            boolean stillListed = activities.stream().anyMatch(a -> a.getProductId().equals(productId));
            if (!stillListed) {
                removeGauge(registry, productId);
                registeredActivityByProduct.remove(productId);
                remainingByProduct.remove(productId);
            }
        }
    }

    private void removeGauge(MeterRegistry registry, Long productId) {
        Gauge gauge = registry.find("seckill.stock.remaining")
                .tag("productId", String.valueOf(productId))
                .gauge();
        if (gauge != null) {
            registry.remove(gauge);
        }
    }

    private void clearAllGauges(MeterRegistry registry) {
        for (Long productId : registeredActivityByProduct.keySet().toArray(Long[]::new)) {
            removeGauge(registry, productId);
        }
        registeredActivityByProduct.clear();
        remainingByProduct.clear();
        activeActivities.set(0);
    }
}
