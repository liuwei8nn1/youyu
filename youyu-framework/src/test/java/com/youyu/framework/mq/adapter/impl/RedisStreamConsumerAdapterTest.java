package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.core.enums.MessageModel;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class RedisStreamConsumerAdapterTest {
    @Test
    @SuppressWarnings("unchecked")
    void scanAdvancesPastFullPageEvenWhenNoEntryIsIdle() {
        var redis = mock(StringRedisTemplate.class);
        StreamOperations<String, Object, Object> stream = mock(StreamOperations.class);
        when(redis.opsForStream()).thenReturn(stream);
        var adapter = new RedisStreamConsumerAdapter(redis, "app");
        var route = new RedisStreamConsumerAdapter.StreamGroup("orders", "app_orders");
        var page = mock(PendingMessages.class);
        var last = mock(PendingMessage.class);
        when(last.getId()).thenReturn(RecordId.of("999-0"));
        when(page.size()).thenReturn(1000);
        when(page.get(999)).thenReturn(last);
        when(page.iterator()).thenReturn(List.of(last).iterator());
        when(stream.pending(anyString(), anyString(), any(Range.class), eq(1000L))).thenReturn(page, null, null);
        adapter.claimPendingMessages(route);
        adapter.claimPendingMessages(route);
        adapter.claimPendingMessages(route);
        verify(stream, times(2)).pending(anyString(), eq("app_orders"), eq(Range.unbounded()), eq(1000L));
        verify(stream).pending(anyString(), eq("app_orders"),
                eq(Range.rightUnbounded(Range.Bound.exclusive("999-0"))), eq(1000L));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pendingUsesActualTagBatchModeAndOriginalRecordId() {
        var redis = mock(StringRedisTemplate.class);
        StreamOperations<String, Object, Object> stream = mock(StreamOperations.class);
        when(redis.opsForStream()).thenReturn(stream);
        var adapter = new RedisStreamConsumerAdapter(redis, "app");
        var single = mock(MqMessageListener.class);
        var batch = mock(MqMessageListener.class);
        String key = RedisStreamProducerAdapter.streamKeyFor("orders");
        String group = "app_orders";
        var pending = mock(PendingMessages.class);
        var entry = mock(PendingMessage.class);
        var id = RecordId.of("42-0");
        when(entry.getId()).thenReturn(id);
        when(entry.getElapsedTimeSinceLastDelivery()).thenReturn(Duration.ofMinutes(2));
        when(pending.iterator()).thenReturn(List.of(entry).iterator());
        when(stream.pending(eq(key), eq(group), any(Range.class), anyLong())).thenReturn(pending);
        when(stream.claim(key, group, "pending-scanner", Duration.ofSeconds(60), id)).thenReturn(List.of(
                record(key, "create", id), record(key, "rollback", RecordId.of("43-0")),
                record(key, "unknown", RecordId.of("44-0"))));
        try {
            adapter.start("orders", "create", "orders", single, 0, MessageModel.CLUSTERING, 0);
            adapter.start("orders", "rollback", "orders", batch, 0, MessageModel.CLUSTERING, 2);
            adapter.claimPendingMessages(new RedisStreamConsumerAdapter.StreamGroup("orders", group));
            var ctx = ArgumentCaptor.forClass(MqMessageContext.class);
            verify(single).onMessage(argThat(msg -> "business-id".equals(msg.messageId())), ctx.capture());
            var batchCtx = ArgumentCaptor.forClass(MqMessageListener.BatchContext.class);
            verify(batch).onBatch(argThat(messages -> messages.size() == 1), batchCtx.capture());
            verify(stream, never()).acknowledge(eq(key), eq(group), any(RecordId[].class));
            ctx.getValue().ack();
            batchCtx.getValue().ackAll();
            verify(stream).acknowledge(key, group, id);
            verify(stream).acknowledge(key, group, RecordId.of("43-0"));
            verify(stream, never()).acknowledge(key, group, RecordId.of("44-0"));
        } finally {
            adapter.stop();
        }
    }

    private MapRecord<String, Object, Object> record(String key, String tag, RecordId id) {
        return MapRecord.create(key, Map.<Object, Object>of("__topic__", "orders", "__tag__", tag,
                "__payload__", "body", "__msg_id__", "business-id")).withId(id);
    }
}
