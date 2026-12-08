package com.youyu.seckill.infrastructure.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 秒杀扣减结果指标（一个领域一个指标类；Gauge 轮询因需反向依赖领域服务而单独放在
 * {@link SeckillStockMetrics}，避免与领域服务形成循环依赖）
 * <p>
 * {@code result} 的三个取值编译期已知，全部提升为字段：{@code @PostConstruct} 注册一次，
 * Lua 扣减路径上零查找、零分配。
 * <p>
 * 指标口径（Prometheus 名）：{@code seckill_stock_deduct_total{result=ok|no_stock|over_limit}}。
 */
@Slf4j
@Component
public class SeckillDeductMetrics {

    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    /** MeterRegistry 不可用（未装配 Actuator）时全部为 null，打点静默跳过 */
    private Counter okCounter;
    private Counter noStockCounter;
    private Counter overLimitCounter;

    public SeckillDeductMetrics(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.meterRegistryProvider = meterRegistryProvider;
    }

    @PostConstruct
    void init() {
        MeterRegistry registry = meterRegistryProvider.getIfAvailable();
        if (registry == null) {
            log.debug("[seckill-metrics] MeterRegistry 不可用，扣减结果指标不采集");
            return;
        }
        okCounter = counter(registry, "ok", "扣减成功");
        noStockCounter = counter(registry, "no_stock", "库存不足");
        overLimitCounter = counter(registry, "over_limit", "超限购");
    }

    private static Counter counter(MeterRegistry registry, String result, String desc) {
        return Counter.builder("seckill.stock.deduct")
                .description("Lua 库存扣减结果：" + desc)
                .tag("result", result)
                .register(registry);
    }

    public void deductOk() {
        if (okCounter != null) {
            okCounter.increment();
        }
    }

    public void deductNoStock() {
        if (noStockCounter != null) {
            noStockCounter.increment();
        }
    }

    public void deductOverLimit() {
        if (overLimitCounter != null) {
            overLimitCounter.increment();
        }
    }
}
