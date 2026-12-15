package com.youyu.framework.mq.enhancer;

import com.youyu.framework.mq.core.YouYuMqMessage;

/** 消费重试耗尽后持久化失败消息，写入失败须向上抛出。 */
public interface DeadLetterService {

    /**
     * 将失败消息写入死信存储。
     * <p>
     * <b>保存失败必须抛异常</b>：调用方（{@code RetryEnhancer}）据此不 ACK 原消息，
     * 交给底层原生重试，避免「死信没落库 + 原消息已被 ACK」导致消息失去可重放记录。
     *
     * @param message 原始消息
     * @param group 实际订阅的消费组
     * @param exception 最终导致失败的异常
     * @param finalRetryCount 最终已重试次数
     */
    void save(YouYuMqMessage message, String group, Exception exception, int finalRetryCount);

    /**
     * 保存一条「投递失败快照」（延时/重试消息到期后发回 topic 失败、尚未耗尽）。
     * <p>
     * 与 {@link #save} 的区别：消息还在 Redis 退避重试中，本快照只用于运维可见与人工重放，
     * 投递成功后由 {@link #delete(Long)} 物理删除；来源类型标记为
     * {@link com.youyu.framework.mq.enhancer.dlq.DeadLetterRecord#SOURCE_DELIVERY}。
     *
     * @return 落库后的记录主键 id（写库失败必须抛异常，不返回 null）
     */
    Long saveDeliveryFailure(String messageId, String topic, String tag, String key,
                             String payload, java.util.Map<String, String> headers, Exception exception);

    /**
     * 物理删除一条死信记录（仅用于投递失败快照在重试成功后清理）。
     *
     * @param id 死信记录主键
     */
    void delete(Long id);
}
