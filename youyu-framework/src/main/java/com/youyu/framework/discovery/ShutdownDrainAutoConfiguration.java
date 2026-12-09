package com.youyu.framework.discovery;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.client.serviceregistry.AbstractAutoServiceRegistration;
import org.springframework.context.annotation.Bean;

/**
 * 停机前提前注销的自动配置。
 * <p>
 * 放在 framework 而不是 starter：网关只依赖 framework，这样网关与业务服务都能装配。
 * 条件只看类是否存在；没有 {@link AbstractAutoServiceRegistration} Bean（如 dev 关闭注册发现）时，
 * 生命周期里取不到实例，直接跳过。
 */
@AutoConfiguration
@ConditionalOnClass(AbstractAutoServiceRegistration.class)
public class ShutdownDrainAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ShutdownDrainLifecycle shutdownDrainLifecycle(
            ObjectProvider<AbstractAutoServiceRegistration<?>> registrationProvider,
            @Value("${youyu.discovery.shutdown-drain-millis:3000}") long drainMillis) {
        return new ShutdownDrainLifecycle(registrationProvider, drainMillis);
    }
}
