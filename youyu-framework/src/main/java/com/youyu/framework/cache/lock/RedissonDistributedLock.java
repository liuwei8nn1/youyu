package com.youyu.framework.cache.lock;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;

/**
 * 基于 Redisson 的分布式锁实现（基础模块 - 通用基础设施）
 * <p>
 * 职责：
 * 1. 封装 Redisson 的技术细节
 * 2. 提供统一的分布式锁接口实现
 * 3. 支持灵活的锁超时配置
 * <p>
 * 注册方式：由 youyu-starter 的 LockAutoConfiguration 通过 @Bean 注册。
 * 本类不使用 @Component（framework 包不在业务服务启动类的扫描范围内）。
 *
 * @since 2026/4/13
 */
@Slf4j
@RequiredArgsConstructor
public class RedissonDistributedLock implements DistributedLock {

    private final RedissonClient redissonClient;

    @Override
    public RLock getLock(String lockKey) {
        return redissonClient.getLock(lockKey);
    }

    @Override
    public boolean tryLock(String lockKey, long waitTime, long leaseTime) throws InterruptedException {
        RLock lock = getLock(lockKey);
        boolean locked = lock.tryLock(waitTime, leaseTime, TimeUnit.SECONDS);
        
        if (locked) {
            log.debug("获取分布式锁成功: {}", lockKey);
        } else {
            log.warn("获取分布式锁失败: {}", lockKey);
        }
        
        return locked;
    }

    /**
     * 不传 leaseTime，走 Redisson 的 watchdog 自动续期（默认 30s 租约、每 10s 续一次）
     * <p>
     * 适合单轮耗时不可预估的长任务：不会因为耗时比预估租约长而中途丢锁。
     */
    @Override
    public boolean tryLock(String lockKey, long waitTime) throws InterruptedException {
        RLock lock = getLock(lockKey);
        boolean locked = lock.tryLock(waitTime, TimeUnit.SECONDS);

        if (locked) {
            log.debug("获取分布式锁成功（watchdog 续期）: {}", lockKey);
        } else {
            log.warn("获取分布式锁失败: {}", lockKey);
        }

        return locked;
    }

    @Override
    public void unlock(String lockKey) {
        RLock lock = getLock(lockKey);
        
        // 只有当前线程持有锁时才释放
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
            log.debug("释放分布式锁: {}", lockKey);
        } else {
            log.warn("尝试释放未持有的锁: {}", lockKey);
        }
    }
}
