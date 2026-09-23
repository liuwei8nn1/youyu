package com.youyu.framework.mq.core;

import java.util.Map;

/**
 * MQ 发送请求（不可变记录）。
 * <p>
 * 三个路由概念独立：
 * <ul>
 *   <li>{@code topic} — 一级分类（必填）</li>
 *   <li>{@code tag}   — 二级分类 / 消费端过滤（可选，RocketMQ 原生 broker 端过滤）</li>
 *   <li>{@code key}   — 业务唯一标识 / 分区键 / 局部有序（可选）</li>
 * </ul>
 * <p>
 * 不要把 topic 和 tag 拼成 "topic:tag" 塞进 topic 字段——tag 有独立语义，补偿表也需要分别落库。
 */
public record SendRequest(
        String topic,
        String tag,
        Object payload,
        String key,
        long delayMillis,
        Map<String, String> headers
) {
    public static SendRequest of(String topic, Object payload) {
        return new SendRequest(topic, null, payload, null, 0, null);
    }

    public static SendRequest of(String topic, String tag, Object payload) {
        return new SendRequest(topic, tag, payload, null, 0, null);
    }

    public static SendRequest of(String topic, String tag, String key, Object payload) {
        return new SendRequest(topic, tag, payload, key, 0, null);
    }

    public static SendRequest delayed(String topic, String tag, Object payload, long delayMillis) {
        return new SendRequest(topic, tag, payload, null, delayMillis, null);
    }

    public static SendRequest delayed(String topic, String tag, String key, Object payload, long delayMillis) {
        return new SendRequest(topic, tag, payload, key, delayMillis, null);
    }
}
