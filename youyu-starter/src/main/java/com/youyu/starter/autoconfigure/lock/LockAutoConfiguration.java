package com.youyu.starter.autoconfigure.lock;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.cache.lock.RedissonDistributedLock;
import org.redisson.api.RedissonClient;
import org.redisson.spring.starter.RedissonAutoConfigurationV4;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 分布式锁自动配置
 * <p>
 * 职责：
 * 1. 注册 {@link DistributedLock} 的唯一实现 {@link RedissonDistributedLock}
 * <p>
 * 说明：framework 中的 RedissonDistributedLock 位于 com.youyu.framework 包，
 * 不在业务服务启动类的扫描范围内，因此统一在此通过 @Bean 注册。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBean(RedissonClient.class)
@AutoConfigureAfter(RedissonAutoConfigurationV4.class)
public class LockAutoConfiguration {

    @Bean
    public DistributedLock redissonDistributedLock(RedissonClient redissonClient) {
        return new RedissonDistributedLock(redissonClient);
    }
}
