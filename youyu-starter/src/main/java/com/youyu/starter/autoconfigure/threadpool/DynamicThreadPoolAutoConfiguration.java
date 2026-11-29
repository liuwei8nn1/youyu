package com.youyu.starter.autoconfigure.threadpool;

import com.youyu.framework.support.threadpool.DynamicThreadPoolManager;
import com.youyu.framework.support.threadpool.DynamicThreadPoolMetrics;
import com.youyu.framework.support.threadpool.DynamicThreadPoolProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 动态线程池自动配置。
 * <p>
 * 配置（application.yml / Nacos）：
 * <pre>{@code
 * youyu:
 *   thread-pool:
 *     enabled: true
 *     pools:
 *       report:
 *         core-size: 4
 *         max-size: 16
 *         queue-capacity: 200
 *         keep-alive-seconds: 60
 * }</pre>
 * 不配置 {@code pools} 时不会注册任何 Bean。业务可用 {@code @Async("reportExecutor")}
 * 或 {@code @Qualifier("reportExecutor")} 注入；业务自建同名 Bean 时不会被覆盖。
 * <p>
 * 关闭方式：{@code youyu.thread-pool.enabled=false}。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "youyu.thread-pool", name = "enabled",
        havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(DynamicThreadPoolProperties.class)
public class DynamicThreadPoolAutoConfiguration {

    /**
     * 指标绑定器。用 {@link ObjectProvider} 延迟拿 MeterRegistry，
     * 避免在线程池注册阶段提前初始化 Actuator；没有 Actuator 时自动退化为不采集。
     */
    @Bean
    public static DynamicThreadPoolMetrics dynamicThreadPoolMetrics(
            ObjectProvider<MeterRegistry> meterRegistryProvider) {
        return new DynamicThreadPoolMetrics(meterRegistryProvider);
    }

    /**
     * 静态 @Bean：BeanDefinitionRegistryPostProcessor 必须尽早实例化，
     * 避免提前初始化整个自动配置类。
     */
    @Bean
    public static DynamicThreadPoolManager dynamicThreadPoolManager(
            DynamicThreadPoolMetrics metrics) {
        return new DynamicThreadPoolManager(metrics);
    }
}
