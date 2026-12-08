package com.youyu.seckill.domain.service;

import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.seckill.domain.key.SeckillRedisKey;
import com.youyu.seckill.domain.model.SeckillActivity;
import com.youyu.seckill.domain.repository.SeckillActivityRepository;
import com.youyu.seckill.infrastructure.metrics.SeckillDeductMetrics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SeckillStockDomainServiceTest {

    @Mock private SeckillActivityRepository activityRepository;
    @Mock private ValueOperations<String, String> valueOperations;
    @Mock private SeckillDeductMetrics deductMetrics;
    @InjectMocks private SeckillStockDomainService service;

    @Test
    @DisplayName("冷缓存回源后填充活动缓存并补建库存，再次查询命中本地缓存")
    void coldLoadCachesActivityAndInitializesStockWithoutRecursiveUpdate() {
        var activity = activity();
        when(activityRepository.findByProductIdIgnoreScope(5L)).thenReturn(activity);
        when(valueOperations.setIfAbsent(eq(SeckillRedisKey.calcStockKey(5L)),
                eq("10"), anyLong(), eq(TimeUnit.SECONDS))).thenReturn(true);

        try (var redis = mockStatic(RedisUtil.class)) {
            redis.when(RedisUtil::opsForValue).thenReturn(valueOperations);

            assertSame(activity, service.getCachedActivity(5L));
            assertSame(activity, service.getCachedActivity(5L));

            verify(activityRepository).findByProductIdIgnoreScope(5L);
            verify(valueOperations).get(SeckillRedisKey.calcActivityKey(5L));
            verify(valueOperations).set(eq(SeckillRedisKey.calcActivityKey(5L)),
                    anyString(), eq(86400L), eq(TimeUnit.SECONDS));
            verify(valueOperations).setIfAbsent(eq(SeckillRedisKey.calcStockKey(5L)),
                    eq("10"), anyLong(), eq(TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("管理端主动缓存活动后直接命中本地缓存")
    void explicitCacheWriteRemainsAvailableToLocalReads() {
        var activity = activity();
        try (var redis = mockStatic(RedisUtil.class)) {
            redis.when(RedisUtil::opsForValue).thenReturn(valueOperations);

            service.cacheActivity(activity);

            assertSame(activity, service.getCachedActivity(5L));
            verifyNoInteractions(activityRepository);
            verify(valueOperations).set(eq(SeckillRedisKey.calcActivityKey(5L)),
                    anyString(), eq(86400L), eq(TimeUnit.SECONDS));
            verifyNoMoreInteractions(valueOperations);
        }
    }

    private static SeckillActivity activity() {
        return SeckillActivity.create(2L, 5L, LocalDateTime.of(2099, 1, 1, 12, 0),
                LocalDateTime.of(2099, 1, 1, 13, 0), 10, 2, new BigDecimal("8.00"));
    }
}
