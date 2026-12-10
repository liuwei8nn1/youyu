package com.youyu.gateway.filter;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 网关在途请求数指标。
 * <p>
 * 暴露 {@code gateway.inflight.requests}（Prometheus 名为 {@code gateway_inflight_requests}），
 * 用于观察网关当前同时处理中的请求数。它只做观测，不做并发限流；需要拦截时另加信号量或
 * Reactor 限流器，不要用 Sentinel 线程数规则（网关的 Entry 在返回 Mono 时就会退出）。
 * <p>
 * 必须在 {@link Mono#doFinally} 里减计数：WebFlux 的 {@code chain.filter()} 返回的是
 * 异步 Mono，普通 {@code finally} 会在返回 Mono 的瞬间执行，统计不到真实处理时长。
 */
@Component
public class GatewayInFlightFilter implements GlobalFilter, Ordered {

    private static final String METRIC_NAME = "gateway.inflight.requests";

    private final AtomicInteger inFlight = new AtomicInteger();

    public GatewayInFlightFilter(MeterRegistry meterRegistry) {
        Gauge.builder(METRIC_NAME, inFlight, AtomicInteger::get)
                .description("网关当前在途请求数")
                .register(meterRegistry);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        inFlight.incrementAndGet();
        try {
            return chain.filter(exchange).doFinally(signal -> inFlight.decrementAndGet());
        } catch (Throwable ex) {
            // 同步异常时 Mono 还没返回，doFinally 不会执行，必须补一次回退
            inFlight.decrementAndGet();
            throw ex;
        }
    }

    @Override
    public int getOrder() {
        // 最高优先级，尽量覆盖后续所有过滤器（包括被鉴权/限流提前拦截的请求）
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
