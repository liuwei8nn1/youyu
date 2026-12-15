package com.youyu.framework.mq.consumer;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.enhancer.DeadLetterService;
import com.youyu.framework.mq.enhancer.DelayMessageDispatcher;
import com.youyu.framework.mq.enhancer.IdempotentInterceptor;
import com.youyu.framework.mq.enhancer.RetryEnhancer;
import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class MqRecoveryTest {
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final MqBacklogMetrics metrics = mock(MqBacklogMetrics.class);
    private final ObjectProvider<DeadLetterService> dlq = mock(ObjectProvider.class);
    private final ObjectProvider<DelayMessageDispatcher> dispatcher = mock(ObjectProvider.class);
    private final MqMessageContext context = mock(MqMessageContext.class);
    private final Handler handler = new Handler();

    @MqConsumer(group = "orders", maxRetryAttempts = 1)
    static class Handler {
        int calls;
        @MqHandler(topic = "orders", tag = "create")
        public void consume(String payload) {
            calls++;
            throw new IllegalArgumentException("rejected");
        }
    }

    private MqMessageListener listener() {
        var adapter = mock(MqConsumerAdapter.class);
        when(adapter.backend()).thenReturn(MqBackend.REDIS_STREAM);
        var retry = new RetryEnhancer(dispatcher, metrics, dlq, mock(ObjectProvider.class));
        var properties = new YouYuMqProperties();
        properties.setBackend(MqBackend.REDIS_STREAM);
        var scanner = new MqConsumerScanner(adapter, retry, new IdempotentInterceptor(redis, properties, "app"), null);
        var application = mock(ApplicationContext.class);
        when(application.getBeansWithAnnotation(MqConsumer.class)).thenReturn(Map.of("handler", handler));
        scanner.setApplicationContext(application);
        scanner.afterSingletonsInstantiated();
        var captor = ArgumentCaptor.forClass(MqMessageListener.class);
        verify(adapter).start(eq("orders"), eq("create"), eq("orders"), captor.capture(), anyInt(), any(), anyInt());
        return captor.getValue();
    }

    private YouYuMqMessage message(int retries) {
        return new YouYuMqMessage.StringPayload("id", "orders", Map.of("__tag__", "create",
                DelayMessageDispatcher.HEADER_RETRY_COUNT, String.valueOf(retries)), "body");
    }

    @Test
    void failedDeadLetterIsReleasedThenRedeliveredAndCompleted() {
        var listener = listener();
        var service = mock(DeadLetterService.class);
        when(dlq.getIfAvailable()).thenReturn(service);
        doThrow(new IllegalStateException("db")).doNothing().when(service).save(any(), eq("orders"), any(), eq(1));
        when(redis.execute(any(RedisScript.class), anyList(), anyString(), anyString()))
                .thenReturn(1L, 1L, 1L, 1L, 0L);
        var message = message(1);
        assertThrows(IllegalStateException.class, () -> listener.onMessage(message, context));
        verify(context, never()).ack();
        verify(metrics).deadLetterSaveFailed();
        verify(redis).execute(any(RedisScript.class), anyList(), anyString(), eq("release"));
        listener.onMessage(message, context);
        listener.onMessage(message, context);
        verify(service, times(2)).save(eq(message), eq("orders"), any(), eq(1));
        verify(context, times(2)).ack();
        assertEquals(2, handler.calls);
    }

    @Test
    void busyClaimAndMissingDeadLetterNeverAck() {
        var listener = listener();
        when(redis.execute(any(RedisScript.class), anyList(), anyString(), anyString())).thenReturn(-1L, 1L, 1L);
        assertThrows(IllegalStateException.class, () -> listener.onMessage(message(1), context));
        assertEquals(0, handler.calls);
        assertThrows(IllegalStateException.class, () -> listener.onMessage(message(1), context));
        verify(metrics).deadLetterSaveFailed();
        verify(context, never()).ack();
    }

    @Test
    void onlySuccessfulRetryEnqueueAcknowledgesOriginalContext() {
        var listener = listener();
        var delay = mock(DelayMessageDispatcher.class);
        when(dispatcher.getIfAvailable()).thenReturn(delay);
        when(redis.execute(any(RedisScript.class), anyList(), anyString(), anyString())).thenReturn(1L);
        doThrow(new IllegalStateException("redis")).doNothing().when(delay).dispatch(anyString(), anyMap(), anyLong());
        assertThrows(IllegalStateException.class, () -> listener.onMessage(message(0), context));
        verify(context, never()).ack();
        listener.onMessage(message(0), context);
        verify(context).ack();
        verify(delay, times(2)).dispatch(eq("orders"), argThat(map -> "create".equals(map.get("__tag__"))
                && "1".equals(map.get(DelayMessageDispatcher.HEADER_RETRY_COUNT))), anyLong());
    }
}
