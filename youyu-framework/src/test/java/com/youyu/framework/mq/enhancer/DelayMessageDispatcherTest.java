package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.mockito.Mockito.*;

@SuppressWarnings({"unchecked", "rawtypes"})
class DelayMessageDispatcherTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final MqBacklogMetrics metrics = mock(MqBacklogMetrics.class);
    private final ZSetOperations<String, String> index = mock(ZSetOperations.class);
    private final String key = RedisKeys.calcMqDelayedKey("log_only", "orders");
    private final DelayMessageDispatcher dispatcher = new DelayMessageDispatcher(redis, null,
            new YouYuMqProperties(), mock(ObjectProvider.class), metrics);

    @Test
    void missingDelivererRenewsPayloadAndDefersRetry() {
        when(redis.opsForZSet()).thenReturn(index);
        when(redis.executePipelined(any(SessionCallback.class)))
                .thenReturn(List.of(Map.of("payload", "body")))
                .thenAnswer(call -> {
                    call.getArgument(0, SessionCallback.class).execute(redis);
                    return List.of();
                });
        dispatcher.processExpiredBatch(key, Set.of("id"));
        verify(metrics).delayedDeliveryFailed("no_deliverer");
        verify(redis).expire(eq(RedisKeys.calcMqDelayedMessageKey("log_only", "orders", "id")), any(Duration.class));
        verify(index).add(eq(key), eq("id"), anyDouble());
        verify(index, never()).remove(eq(key), any(Object[].class));
    }

    @Test
    void expiredPayloadIsCountedOnlyWhenIndexStillExists() {
        when(redis.opsForZSet()).thenReturn(index);
        when(redis.executePipelined(any(SessionCallback.class))).thenReturn(List.of(Map.of()));
        when(index.remove(key, "id")).thenReturn(1L, 0L);
        dispatcher.processExpiredBatch(key, Set.of("id"));
        dispatcher.processExpiredBatch(key, Set.of("id"));
        verify(metrics).delayedDeliveryFailed("expired");
    }
}
