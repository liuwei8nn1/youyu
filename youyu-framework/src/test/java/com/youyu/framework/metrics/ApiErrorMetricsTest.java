package com.youyu.framework.metrics;

import com.youyu.common.exception.Fault;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link ApiErrorMetrics} 的测试：fault/uri 维度、业务码下钻、兜底码过滤、无 Actuator 时降级为 no-op。
 */
class ApiErrorMetricsTest {

    private static ObjectProvider<MeterRegistry> providerOf(MeterRegistry registry) {
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        if (registry != null) {
            beanFactory.registerSingleton("meterRegistry", registry);
        }
        return beanFactory.getBeanProvider(MeterRegistry.class);
    }

    @Test
    @DisplayName("200 掩盖的失败按 fault + uri 计数，能下钻到接口")
    void recordsMaskedByFaultAndUri() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        metrics.recordMasked(Fault.BUSINESS, "409001", "/product/{id}/stock", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "409001", "/product/{id}/stock", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "400", "/order", "test.rejected");

        assertEquals(3.0, registry.get(ApiErrorMetrics.BUSINESS_REASON_METRIC).tag("key", "test.rejected").counter().count());
        assertEquals(2.0, registry.get(ApiErrorMetrics.ERROR_METRIC)
                .tags("fault", "business", "uri", "/product/{id}/stock").counter().count());
        assertEquals(1.0, registry.get(ApiErrorMetrics.ERROR_METRIC)
                .tags("fault", "business", "uri", "/order").counter().count());
    }

    @Test
    @DisplayName("拿不到控制器模板时 uri 落到 unmapped，不会产生空标签 series")
    void fallsBackToUnmappedUri() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        metrics.recordMasked(Fault.BUSINESS, "400", null, "test.rejected");

        assertEquals(1.0, registry.get(ApiErrorMetrics.ERROR_METRIC)
                .tags("fault", "business", "uri", ApiErrorMetrics.UNMAPPED_URI).counter().count());
    }

    @Test
    @DisplayName("业务码只记显式码：通用 400 / 400001 / 500 不进 code 维度，避免 TopN 被垃圾值占满")
    void skipsFallbackCodes() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        metrics.recordMasked(Fault.BUSINESS, "401003", "/auth/token", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "401003", "/auth/token", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "403002", "/auth/role", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "400", "/product", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "400001", "/product", "test.rejected");
        metrics.recordMasked(Fault.BUSINESS, "500", "/product", "test.rejected");

        assertEquals(2.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "401003").counter().count());
        assertEquals(1.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "403002").counter().count());
        assertEquals(0, registry.find(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "400").counters().size());
    }

    @Test
    @DisplayName("非 BUSINESS 的失败不记进 200 掩盖的指标：它们有真实状态码")
    void ignoresFaultsWithRealStatusCodes() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        metrics.recordMasked(Fault.CLIENT, "400", "/order", "test.rejected");

        // CLIENT 已提升为真实 4xx，由 http_server_requests 记；这里不应再有一条重复曲线
        assertEquals(0, registry.find(ApiErrorMetrics.ERROR_METRIC)
                .tags("fault", "client", "uri", "/order").counters().size());
    }

    @Test
    @DisplayName("拿不到 MeterRegistry 时降级为 no-op，不抛异常")
    void degradesWithoutRegistry() {
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(null));

        assertDoesNotThrow(() -> metrics.recordMasked(Fault.BUSINESS, "409001", "/order", "test.rejected"));
        assertDoesNotThrow(() -> metrics.recordMasked(null, null, null, "test.rejected"));
        assertDoesNotThrow(() -> metrics.recordMissingI18nKey("base.key"));
    }
}
