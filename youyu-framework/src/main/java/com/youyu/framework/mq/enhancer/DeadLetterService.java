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
}
