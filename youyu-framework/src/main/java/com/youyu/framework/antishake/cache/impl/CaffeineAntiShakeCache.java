package com.youyu.framework.antishake.cache.impl;

import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.youyu.framework.antishake.cache.AntiShakeCache;
import lombok.extern.slf4j.Slf4j;

/**
 * 基于 Caffeine 的本地防抖缓存实现
 * <p>
 * 语义：每个 key 写入一个「过期时间戳」，在过期前重复请求一律拒绝。
 * <p>
 * 关键点：
 * <ol>
 *   <li>{@code asMap().putIfAbsent} 是原子操作，并发双击只会有一个请求拿到执行权；</li>
 *   <li>按条目过期时间精确清理（{@link Expiry}），不依赖 maximumSize 淘汰，
 *       避免流量高峰把仍有效的 key 挤掉；</li>
 *   <li>容量只是内存保护上限，正常流量下不会触发淘汰。</li>
 * </ol>
 * 适用场景：单实例部署，或网关/负载均衡按用户维度做粘性路由（同一用户的请求固定落到同一实例）。
 * 多实例且无粘性路由时，防护强度约为 1/实例数，应改用 REDIS。
 */
@Slf4j
public class CaffeineAntiShakeCache implements AntiShakeCache {

    /** 默认内存保护上限 */
    public static final long DEFAULT_MAX_SIZE = 100_000L;

    /** 按条目过期时间清理，value 是绝对过期时间（毫秒） */
    private static final Expiry<String, Long> EXPIRE_AT = new Expiry<>() {
        @Override
        public long expireAfterCreate(String key, Long expireAtMillis, long currentTime) {
            long remainingMillis = expireAtMillis - System.currentTimeMillis();
            return TimeUnit.MILLISECONDS.toNanos(Math.max(0L, remainingMillis));
        }

        @Override
        public long expireAfterUpdate(String key, Long value, long currentTime, long currentDuration) {
            return currentDuration;
        }

        @Override
        public long expireAfterRead(String key, Long value, long currentTime, long currentDuration) {
            return currentDuration;
        }
    };

    private final Cache<String, Long> cache;

    public CaffeineAntiShakeCache() {
        this(DEFAULT_MAX_SIZE);
    }

    public CaffeineAntiShakeCache(long maximumSize) {
        this.cache = Caffeine.newBuilder()
                .initialCapacity(1024)
                .maximumSize(maximumSize)
                .expireAfter(EXPIRE_AT)
                .build();
    }

    @Override
    public boolean tryAcquire(String key, long intervalMs) {
        long now = System.currentTimeMillis();
        Long expireAt = now + intervalMs;

        // 原子占位：并发请求只有一个能成功写入
        Long previous = cache.asMap().putIfAbsent(key, expireAt);
        if (previous == null) {
            log.debug("防抖放行（本地）：key={}, 间隔={}ms", key, intervalMs);
            return true;
        }

        if (previous > now) {
            log.debug("防抖限制（本地）：key={}, 剩余时间={}ms", key, previous - now);
            return false;
        }

        // 已过期但尚未被 Caffeine 清理：用 CAS 替换，只有一个并发请求能成功
        boolean replaced = cache.asMap().replace(key, previous, expireAt);
        if (replaced) {
            log.debug("防抖重新占用（本地）：key={}, 间隔={}ms", key, intervalMs);
        }
        return replaced;
    }
}
