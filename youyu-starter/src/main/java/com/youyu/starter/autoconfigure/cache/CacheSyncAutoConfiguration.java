package com.youyu.starter.autoconfigure.cache;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.cache.sync.alert.*;
import com.youyu.framework.cache.sync.metrics.CacheSyncMetrics;
import com.youyu.framework.cache.sync.config.CacheSyncProperties;
import com.youyu.framework.cache.sync.core.*;
import com.youyu.framework.cache.sync.core.impl.RedisStreamCacheSyncPublisher;
import com.youyu.framework.warn.core.MsgWarnChannel;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CacheSyncProperties.class)
@ConditionalOnProperty(prefix = "youyu.cache-sync", name = "enabled", havingValue = "true")
@AutoConfigureAfter(org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration.class)
public class CacheSyncAutoConfiguration {

    @Bean
    public CacheSyncMetrics cacheSyncMetrics() {
        return new CacheSyncMetrics();
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    public CacheSyncPublisher cacheSyncPublisher(StringRedisTemplate stringRedisTemplate,
                                                 CacheSyncProperties properties,
                                                 CacheSyncMetrics metrics,
                                                 CacheSyncAlertHandler alertHandler,
                                                 @Autowired(required = false) DistributedLock distributedLock) {
        return new RedisStreamCacheSyncPublisher(stringRedisTemplate, properties, metrics, alertHandler, distributedLock);
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    public CacheSyncConsumer cacheSyncConsumer(StringRedisTemplate stringRedisTemplate,
                                               CacheSyncProperties properties,
                                               CacheSyncMetrics metrics,
                                               CacheSyncAlertHandler alertHandler) {
        return new CacheSyncConsumer(stringRedisTemplate, properties, metrics, alertHandler);
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    public com.youyu.framework.cache.sync.aspect.LocalCacheEvictAspect localCacheEvictAspect(CacheSyncPublisher cacheSyncPublisher) {
        return new com.youyu.framework.cache.sync.aspect.LocalCacheEvictAspect(cacheSyncPublisher);
    }

    @Bean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnMissingBean
    public CacheSyncAlertHandler cacheSyncAlertHandler(@Autowired(required = false) MsgWarnChannel msgWarnChannel) {
	    if (msgWarnChannel == null) {
		    return new DefaultCacheSyncAlertHandler();
	    }
        return new CacheSyncAlertHandler(){
            @Override
            public void handle(CacheSyncAlertEvent event) {
                msgWarnChannel.sendBugMsgAsync(event.buildLogMessage());
            }
        };
    }

    /**
     * 指标绑定（独立 @Bean，不能用 @Autowired 方法写在配置类上 —— 那会在配置类
     * 实例化阶段就强引自己的 @Bean（cacheSyncMetrics），构成配置类自引用循环）
     */
    @Bean
    public org.springframework.beans.factory.InitializingBean cacheSyncMetricsBinder(
            @Autowired(required = false) MeterRegistry meterRegistry,
            CacheSyncMetrics metrics,
            CacheSyncProperties properties) {
        return () -> {
            if (meterRegistry != null && properties.isEnableMetrics()) {
                metrics.bindTo(meterRegistry);
            }
        };
    }

}
