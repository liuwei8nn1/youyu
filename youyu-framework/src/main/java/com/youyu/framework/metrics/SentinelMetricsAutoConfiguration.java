package com.youyu.framework.metrics;

import com.alibaba.csp.sentinel.metric.extension.MetricExtension;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Sentinel 拦截指标自动配置
 * <p>
 * 放在 framework 而非 starter：网关只依赖 framework（不依赖 starter），
 * 这样网关与业务服务都能装配到同一个 {@link SentinelMetricsExtension}。
 * <p>
 * 这里刻意不用 {@code @ConditionalOnBean(MeterRegistry.class)}：Boot 4 的
 * {@code CompositeMeterRegistryAutoConfiguration} 没有声明相对顺序，仅靠
 * {@code after = MetricsAutoConfiguration} 不能保证它在前面，条件会在「Bean 定义阶段」误判为 false，
 * 导致扩展静默不注册。改为在实例化阶段用 {@link ObjectProvider} 取，此时所有 Bean 定义都已注册。
 */
@AutoConfiguration
@ConditionalOnClass({MetricExtension.class, MeterRegistry.class})
public class SentinelMetricsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SentinelMetricsExtension sentinelMetricsExtension(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        return new SentinelMetricsExtension(meterRegistryProvider.getIfAvailable());
    }
}
