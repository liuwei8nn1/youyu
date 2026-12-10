package com.youyu.framework.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link ApiErrorMetrics} 的测试：场景预注册、业务码缓存、无 Actuator 时降级为 no-op。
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
    @DisplayName("场景计数按 type 累加，且所有场景在构造时就已注册（面板不会因为没发生过而缺 series）")
    void recordsSceneErrors() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        for (String scene : ApiErrorMetrics.SCENES) {
            assertEquals(0.0, registry.get(ApiErrorMetrics.ERROR_METRIC).tag("type", scene).counter().count());
        }

        metrics.record(ApiErrorMetrics.DOMAIN);
        metrics.record(ApiErrorMetrics.DOMAIN);
        metrics.record(ApiErrorMetrics.VALIDATION);

        assertEquals(2.0, registry.get(ApiErrorMetrics.ERROR_METRIC).tag("type", "domain").counter().count());
        assertEquals(1.0, registry.get(ApiErrorMetrics.ERROR_METRIC).tag("type", "validation").counter().count());
    }

    @Test
    @DisplayName("业务码按 code 累加，同一个码复用同一个 Counter")
    void recordsBusinessErrors() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(registry));

        metrics.recordBusiness("401003");
        metrics.recordBusiness("401003");
        metrics.recordBusiness("403002");

        assertEquals(2.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "401003").counter().count());
        assertEquals(1.0, registry.get(ApiErrorMetrics.BUSINESS_ERROR_METRIC).tag("code", "403002").counter().count());
    }

    @Test
    @DisplayName("拿不到 MeterRegistry 时降级为 no-op，不抛异常")
    void degradesWithoutRegistry() {
        ApiErrorMetrics metrics = new ApiErrorMetrics(providerOf(null));

        assertDoesNotThrow(() -> metrics.record(ApiErrorMetrics.VALIDATION));
        assertDoesNotThrow(() -> metrics.recordBusiness("500"));
        assertDoesNotThrow(() -> metrics.record(null));
    }
}
