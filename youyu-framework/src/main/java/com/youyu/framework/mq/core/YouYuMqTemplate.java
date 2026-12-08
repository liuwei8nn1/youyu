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
 * // 带 key（业务 Key：排查反查用，无唯一性，内容由业务自定义）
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

    /**
     * 严格模式发送：消息预写记录与业务数据<b>同一个本地事务</b>落库，事务提交后自动发送。
     * <p>
     * 解决的问题：普通发送（事务提交后调用）存在"提交后、发送前进程崩溃"的丢失窗口。
     * 本方法把"要发的消息"预写进补偿表（与业务变更同事务，业务回滚记录随之消失），
     * 提交后自动发送，成功物理删除记录，失败由补偿任务重发——丢失窗口被关闭，
     * 同时天然规避"消费者比事务提交快、查不到数据"的竞态（发送严格发生在提交之后）。
     * <p>
     * 使用约束：
     * <ul>
     *   <li>必须在业务事务内调用，无事务直接抛 {@link IllegalArgumentException}；</li>
     *   <li>代价是每条消息多一次 insert + 一次 delete，且 insert 在业务事务内会拉长持锁时间——
     *       <b>只用于低频高价值消息</b>（支付结果、库存变更等），高并发场景请用普通 send；</li>
     *   <li>messageKey 建议按「事件类型 + 业务ID」粒度生成（如 {@code ORDER_CREATED_123}）：
     *       消费端若用 key 做幂等判重，两个不同事件撞 key 会被误杀；多数场景存业务 ID 即可，
     *       topic / tag 已能定位业务。</li>
     * </ul>
     * <p>
     * 仅框架默认模板（{@code DefaultYouYuMqTemplate}）实现本方法，且要求 MQ 补偿机制启用
     * （{@code youyu.mq.compensation.enabled} 默认 true，需要 DataSource + 补偿表）。
     *
     * @param request 发送请求
     */
    void sendStrict(SendRequest request);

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
