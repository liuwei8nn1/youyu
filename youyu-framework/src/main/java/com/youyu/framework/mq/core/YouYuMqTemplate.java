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

    /**
     * 发送失败时<b>直接抛异常且不写补偿表</b>，供补偿任务重发使用。
     * <p>
     * 为什么补偿重发不能用 {@link #send(SendRequest)}：普通发送失败会自动落一条新的补偿记录并正常返回，
     * 补偿任务会误以为重发成功、把原记录标记为成功，同时不断产生新记录。
     * <p>
     * 默认实现退回 {@link #send(SendRequest)} 以兼容自定义实现；自定义实现的 send 若会吞异常，
     * 必须覆写本方法才能真正让补偿任务感知失败。
     */
    default void sendWithoutCompensation(SendRequest request) {
        send(request);
    }

    /** 异步发送（CompletableFuture，异常不吞） */
    CompletableFuture<Void> sendAsync(SendRequest request);
}
