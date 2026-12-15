package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.SetOperations;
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
            new YouYuMqProperties(), mock(ObjectProvider.class), metrics, mock(ObjectProvider.class));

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

    @Test
    void deliveryFailureAboveThresholdSavesSnapshot() {
        DeadLetterService dlq = mock(DeadLetterService.class);
        ObjectProvider<DeadLetterService> dlqProvider = mock(ObjectProvider.class);
        when(dlqProvider.getIfAvailable()).thenReturn(dlq);
        when(dlq.saveDeliveryFailure(any(), any(), any(), any(), any(), any(), any())).thenReturn(123L);

        YouYuMqProperties props = new YouYuMqProperties();
        props.getDelay().setDeliveryFailThreshold(3);

        when(redis.opsForZSet()).thenReturn(index);
        when(redis.opsForSet()).thenReturn(mock(SetOperations.class));
        when(redis.opsForHash()).thenReturn(mock(HashOperations.class));

        DelayMessageDispatcher d = new DelayMessageDispatcher(redis, null, props,
                mock(ObjectProvider.class), metrics, dlqProvider);
        d.registerDeliverer(key, "orders", (details, topic) -> {
            throw new RuntimeException("send fail");
        });

        when(redis.executePipelined(any(SessionCallback.class)))
                .thenReturn(List.of(Map.of(
                        "payload", "body",
                        "__message_id__", "m1",
                        "__send_fail_count__", "2")))
                .thenAnswer(call -> {
                    call.getArgument(0, SessionCallback.class).execute(redis);
                    return List.of();
                });

        d.processExpiredBatch(key, Set.of("id"));

        verify(dlq).saveDeliveryFailure(eq("m1"), eq("orders"), any(), any(), eq("body"), any(), any());
    }

    @Test
    void deliveryFailureBelowThresholdDoesNotSaveSnapshot() {
        DeadLetterService dlq = mock(DeadLetterService.class);
        ObjectProvider<DeadLetterService> dlqProvider = mock(ObjectProvider.class);
        when(dlqProvider.getIfAvailable()).thenReturn(dlq);

        YouYuMqProperties props = new YouYuMqProperties();
        props.getDelay().setDeliveryFailThreshold(5);

        when(redis.opsForZSet()).thenReturn(index);
        when(redis.opsForSet()).thenReturn(mock(SetOperations.class));
        when(redis.opsForHash()).thenReturn(mock(HashOperations.class));

        DelayMessageDispatcher d = new DelayMessageDispatcher(redis, null, props,
                mock(ObjectProvider.class), metrics, dlqProvider);
        d.registerDeliverer(key, "orders", (details, topic) -> {
            throw new RuntimeException("send fail");
        });

        when(redis.executePipelined(any(SessionCallback.class)))
                .thenReturn(List.of(Map.of("payload", "body", "__send_fail_count__", "0")))
                .thenAnswer(call -> {
                    call.getArgument(0, SessionCallback.class).execute(redis);
                    return List.of();
                });

        d.processExpiredBatch(key, Set.of("id"));

        verify(dlq, never()).saveDeliveryFailure(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void deliverySuccessDeletesSnapshot() {
        DeadLetterService dlq = mock(DeadLetterService.class);
        ObjectProvider<DeadLetterService> dlqProvider = mock(ObjectProvider.class);
        when(dlqProvider.getIfAvailable()).thenReturn(dlq);

        when(redis.opsForZSet()).thenReturn(index);
        when(redis.opsForSet()).thenReturn(mock(SetOperations.class));

        DelayMessageDispatcher d = new DelayMessageDispatcher(redis, null, new YouYuMqProperties(),
                mock(ObjectProvider.class), metrics, dlqProvider);
        d.registerDeliverer(key, "orders", (details, topic) -> { });

        when(redis.executePipelined(any(SessionCallback.class)))
                .thenReturn(List.of(Map.of(
                        "payload", "body",
                        "__message_id__", "m1",
                        "__dlq_record_id__", "123")))
                .thenAnswer(call -> {
                    call.getArgument(0, SessionCallback.class).execute(redis);
                    return List.of();
                });

        d.processExpiredBatch(key, Set.of("id"));

        verify(dlq).delete(123L);
    }
}
