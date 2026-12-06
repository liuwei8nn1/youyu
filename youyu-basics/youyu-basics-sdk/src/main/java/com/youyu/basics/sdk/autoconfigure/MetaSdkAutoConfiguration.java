package com.youyu.basics.sdk.autoconfigure;

import com.youyu.basics.api.meta.MetaFeignClient;
import com.youyu.basics.sdk.meta.MetaClient;
import com.youyu.framework.cache.sync.config.CacheSyncProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * meta 配置 SDK 自动配置。
 * <p>
 * <b>触发条件：容器里存在 {@link MetaFeignClient} Bean</b>。引用方需要在自己的
 * {@code @EnableFeignClients} 中加入 {@code MetaFeignClient}，或提供一个本地实现（测试桩）。
 * <p>
 * {@link MetaClient} 自己持有本地缓存并实现 {@code CacheCleanHandler}，遵循
 * 「谁持有缓存谁清理」的缓存同步约定，不再额外拆缓存类和转发处理器。
 * <p>
 * {@code CacheSyncConsumer} 启动时会收集并实例化所有 {@code CacheCleanHandler}，
 * 因此只要存在 {@link MetaFeignClient}，就必须开启 {@code youyu.cache-sync.enabled=true}，
 * 否则 {@link MetaClient} 构造时直接失败，避免多实例长期读旧配置。
 */
@AutoConfiguration
@ConditionalOnClass(MetaFeignClient.class)
@ConditionalOnBean(MetaFeignClient.class)
public class MetaSdkAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public MetaClient metaClient(MetaFeignClient metaFeignClient,
                                 ObjectProvider<CacheSyncProperties> cacheSyncProperties) {
        CacheSyncProperties properties = cacheSyncProperties.getIfAvailable();
        return new MetaClient(metaFeignClient, properties != null && properties.isEnabled());
    }
}
