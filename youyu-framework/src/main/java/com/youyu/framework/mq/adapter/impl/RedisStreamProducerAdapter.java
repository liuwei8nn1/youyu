package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Redis Stream 生产者适配器（本地/开发环境替代 RocketMQ）。
 * <p>
 * 每个 topic 独立一个 Stream key（{@code yy:mq:stream:{topic}}），避免热点 topic 刷屏导致冷门 topic 饥饿。
 * <p>
 * tag 处理：Redis Stream 原生没有 tag 概念，adapter 把它写进 Stream record 的 {@code __tag__} 字段，
 * 消费端（{@code RedisStreamConsumerAdapter}）收到后应用层过滤。
 */
@Slf4j
@RequiredArgsConstructor
public class RedisStreamProducerAdapter implements MqProducerAdapter {

    /** Stream key 前缀，完整 key = STREAM_PREFIX + topic */
    static final String STREAM_PREFIX = "yy:mq:stream:";

    /**
     * 单条 Stream 的保留上限（近似裁剪，MAXLEN ~）。
     * <p>
     * XACK 只清 Pending 记录、不删条目，不裁剪的话 Stream 只增不减，长跑的开发环境会把 Redis 内存吃光。
     */
    private static final long STREAM_MAX_LENGTH = 10_000L;

    static final String FIELD_TOPIC = "__topic__";
    static final String FIELD_TAG = "__tag__";
    static final String FIELD_MSG_ID = "__msg_id__";
    static final String FIELD_KEY = "__key__";
    static final String FIELD_PAYLOAD = "__payload__";

    private final StringRedisTemplate stringRedisTemplate;

    /** 按 topic 生成 Stream key */
    static String streamKeyFor(String topic) {
        return STREAM_PREFIX + topic;
    }

    @Override
    public void doSend(YouYuMqMessage message, String tag, String key) {
        Map<String, String> record = new LinkedHashMap<>();
        record.put(FIELD_TOPIC, message.topic());
        record.put(FIELD_TAG, tag != null ? tag : "");
        record.put(FIELD_MSG_ID, message.messageId());
        record.put(FIELD_KEY, key != null ? key : "");
        record.put(FIELD_PAYLOAD, extractPayload(message));
        // 业务 headers 也塞进 Stream record（前缀 "__h__:"），包括 TraceId
        if (message.headers() != null) {
            for (Map.Entry<String, String> e : message.headers().entrySet()) {
                record.put("__h__:" + e.getKey(), e.getValue());
            }
        }
        String streamKey = streamKeyFor(message.topic());
        stringRedisTemplate.opsForStream().add(streamKey, record);
        // 近似裁剪（MAXLEN ~）：开销 O(1)，代价是条数不精确。开发环境可容忍极小概率裁掉尚未消费的旧条目，
        // 生产走 RocketMQ，不受这里影响。
        stringRedisTemplate.opsForStream().trim(streamKey, STREAM_MAX_LENGTH, true);
    }

    @Override
    public MqBackend backend() {
        return MqBackend.REDIS_STREAM;
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) return sp.payload();
        if (message instanceof YouYuMqMessage.BytesPayload bp) return new String(bp.payload());
        return "";
    }
}
