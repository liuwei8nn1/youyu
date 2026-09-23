package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.enums.MessageModel;
import lombok.extern.slf4j.Slf4j;

/**
 * 仅打日志的 MQ 消费者适配器（本地无 Redis 兜底）。
 * <p>
 * 不会收到任何消息。start()/stop() 只是日志。
 * 开发者看到 @MqConsumer 已注册、日志安静，就知道当前是 LogOnly 模式。
 */
@Slf4j
public class LogOnlyConsumerAdapter implements MqConsumerAdapter {

    @Override
    public void start(String topic, String tag, String group, MqMessageListener listener,
                      int concurrency, MessageModel model, int batchSize) {
        log.info("[MQ-LogOnly] CONSUMER_REGISTER  topic={}, tag={}, group={}, concurrency={}, model={}, batchSize={}",
                topic, tag, group, concurrency, model, batchSize);
        log.warn("[MQ-LogOnly] 当前是纯日志模式，不会收到任何消息。需要实际消费请改用 backend=rocketmq 或 backend=redis_stream");
    }

    @Override
    public void stop() {
        log.info("[MQ-LogOnly] CONSUMER_STOP");
    }

    @Override
    public void ack(String topic, String group, String messageId) {
        log.debug("[MQ-LogOnly] ACK topic={}, group={}, msgId={}", topic, group, messageId);
    }

    @Override
    public void nack(String topic, String group, String messageId) {
        log.debug("[MQ-LogOnly] NACK topic={}, group={}, msgId={}", topic, group, messageId);
    }

    @Override
    public MqBackend backend() {
        return MqBackend.LOG_ONLY;
    }
}
