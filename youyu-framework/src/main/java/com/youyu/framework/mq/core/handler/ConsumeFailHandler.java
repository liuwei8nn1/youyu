package com.youyu.framework.mq.core.handler;

import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;

@FunctionalInterface
public interface ConsumeFailHandler {
    /**
     * 处理消费失败
     * @param message 失败的原始消息
     * @param exception 消费时抛出的异常
     * @param retryCount 已重试次数
     * @param context 消费上下文（含手动 ack/nack/写DLQ 的能力）
     */
    void handle(YouYuMqMessage message, Exception exception, int retryCount, MqMessageContext context);
}
