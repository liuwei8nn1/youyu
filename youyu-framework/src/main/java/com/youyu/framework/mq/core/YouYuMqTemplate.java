package com.youyu.framework.mq.core;

import java.util.concurrent.CompletableFuture;

/**
 * MQ 统一模板接口 — 业务方的唯一入口。
 * <p>
 * 使用场景：
 * <pre>{@code
 * // 最简：立即发送
 * youYuMqTemplate.send("order_timeout", body);
 *
 * // 带 tag（RocketMQ 原生过滤；其他底层自动写 headers["__tag__"]）
 * youYuMqTemplate.send("order_timeout", "cancel", body);
 *
 * // 带 key（业务唯一标识 / 分区键 / 局部有序）
 * youYuMqTemplate.sendWithKey("order_timeout", "12345", body);
 *
 * // 延时 30 分钟
 * youYuMqTemplate.sendDelay("order_timeout", body, 30 * 60 * 1000L);
 *
 * // 完整参数
 * youYuMqTemplate.send(SendRequest.of("topic", "tag", "key", payload));
 * }</pre>
 */
public interface YouYuMqTemplate {

    /** 立即发送（无 tag、无 key） */
    void send(String topic, Object payload);

    /** 立即发送（带 tag，无 key） */
    void send(String topic, String tag, Object payload);

    /** 立即发送（带 tag + key） */
    void sendWithKey(String topic, String tag, String key, Object payload);

    /** 延时发送（毫秒，无 tag、无 key） */
    void sendDelay(String topic, Object payload, long delayMillis);

    /** 延时发送（毫秒，带 tag） */
    void sendDelay(String topic, String tag, Object payload, long delayMillis);

    /** 完整参数发送 */
    void send(SendRequest request);

    /** 异步发送（CompletableFuture，异常不吞） */
    CompletableFuture<Void> sendAsync(SendRequest request);
}
