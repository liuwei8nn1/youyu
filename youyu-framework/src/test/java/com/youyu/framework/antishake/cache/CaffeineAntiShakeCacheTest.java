package com.youyu.framework.antishake.cache;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.youyu.framework.antishake.cache.impl.CaffeineAntiShakeCache;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地防抖缓存并发与过期行为测试
 */
class CaffeineAntiShakeCacheTest {

    @Test
    void concurrentRequestsShouldOnlyPassOnce() throws InterruptedException {
        CaffeineAntiShakeCache cache = new CaffeineAntiShakeCache(1000);
        int threads = 100;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger passed = new AtomicInteger();

        for (int i = 0; i < threads; i++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await();
                    if (cache.tryAcquire("k:concurrent", 1000)) {
                        passed.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
            thread.start();
        }

        start.countDown();
        assertTrue(done.await(10, TimeUnit.SECONDS), "并发测试超时");
        assertEquals(1, passed.get(), "同一窗口内只应有一个请求通过");
    }

    @Test
    void shouldAllowAgainAfterInterval() throws InterruptedException {
        CaffeineAntiShakeCache cache = new CaffeineAntiShakeCache(1000);

        assertTrue(cache.tryAcquire("k:expire", 100));
        assertFalse(cache.tryAcquire("k:expire", 100));

        Thread.sleep(150);
        assertTrue(cache.tryAcquire("k:expire", 100), "窗口结束后应重新放行");
    }

    @Test
    void differentKeysShouldNotInterfere() {
        CaffeineAntiShakeCache cache = new CaffeineAntiShakeCache(1000);
        assertTrue(cache.tryAcquire("k:a", 1000));
        assertTrue(cache.tryAcquire("k:b", 1000));
    }
}
