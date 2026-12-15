package com.youyu.order.infrastructure.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 订单业务指标持有类（订单漏斗）
 * <p>
 * 取值域编译期已知的维度全部"提升"为字段：{@code @PostConstruct} 注册一次，业务调用零查找、零分配。
 * 只有取值不可枚举的维度才进 key：{@code order.timeout} 的 {@code orderType} 来自 MQ 消息，
 * 未知值也要能计数，所以用「变量本身当 key」的小 map 缓存。
 * <p>
 * 指标口径（Prometheus 名）：
 * <ul>
 *   <li>{@code order_create_total} — 秒杀订单建单成功（不能用 {@code order.created}：
 *       Micrometer 会把 {@code _created} 当 OpenMetrics 保留后缀剥掉，最终暴露成 {@code order_total}）；</li>
 *   <li>{@code order_pay_total{result=success|fail,orderType}} — 支付结果；</li>
 *   <li>{@code order_timeout_total{orderType}} — 超时关单（仅真正取消的订单）。</li>
 * </ul>
 */
@Slf4j
@Component
public class OrderMetrics {

    private final ObjectProvider<MeterRegistry> meterRegistryProvider;

    /** MeterRegistry 不可用（未装配 Actuator）时为 null，打点静默跳过 */
    private MeterRegistry registry;
    private Counter orderCreated;
    /** orderType → 支付成功/失败计数（秒杀漏斗只取 orderType=SECKILL） */
    private final Map<String, Counter> paySuccessCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> payFailCounters = new ConcurrentHashMap<>();
    /** orderType → 超时计数（取值来自消息，不可枚举，用变量本身当 key） */
    private final Map<String, Counter> timeoutCounters = new ConcurrentHashMap<>();

    public OrderMetrics(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        this.meterRegistryProvider = meterRegistryProvider;
    }

    @PostConstruct
    void init() {
        registry = meterRegistryProvider.getIfAvailable();
        if (registry == null) {
            log.debug("[order-metrics] MeterRegistry 不可用，订单指标不采集");
            return;
        }
        orderCreated = Counter.builder("order.create")
                .description("秒杀订单建单成功数")
                .register(registry);
    }

    /** 订单漏斗第一环：MQ 建单成功 */
    public void onOrderCreated() {
        if (orderCreated != null) {
            orderCreated.increment();
        }
    }

    /** 订单漏斗第二环：支付结果（orderType 区分普通/秒杀订单，秒杀漏斗只取 SECKILL） */
    public void onPayResult(String orderType, boolean success) {
        if (registry == null) {
            return;
        }
        String type = orderType == null ? "unknown" : orderType;
        Map<String, Counter> counters = success ? paySuccessCounters : payFailCounters;
        counters.computeIfAbsent(type, t -> Counter.builder("order.pay")
                        .description("订单支付结果")
                        .tag("result", success ? "success" : "fail")
                        .tag("orderType", t)
                        .register(registry))
                .increment();
    }

    /** 订单漏斗末环：超时关单（仅真正取消的订单计数） */
    public void onOrderTimeout(String orderType) {
        if (registry == null) {
            return;
        }
        String type = orderType == null ? "unknown" : orderType;
        timeoutCounters.computeIfAbsent(type, t -> Counter.builder("order.timeout")
                        .description("超时关单数")
                        .tag("orderType", t)
                        .register(registry))
                .increment();
    }
}
