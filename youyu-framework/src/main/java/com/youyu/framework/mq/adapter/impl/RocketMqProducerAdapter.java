package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.support.MessageBuilder;

/**
 * RocketMQ 生产者适配器。
 * <p>
 * tag 直接用 RocketMQ 原生的 broker 端过滤能力（subscribe("topicA", "tagA||tagB")）。
 * key 映射到 RocketMQ Message.setKeys()（同一 key 进入同一 queue → 局部有序）。
 */
@Slf4j
@RequiredArgsConstructor
public class RocketMqProducerAdapter implements MqProducerAdapter {

    private final RocketMQTemplate rocketMQTemplate;

    @Override
    public void doSend(YouYuMqMessage message, String tag, String key) {
        // RocketMQTemplate.syncSend 的 destination 格式是 "topic:tag"
        String destination = message.topic();
        if (tag != null && !tag.isEmpty()) {
            destination += ":" + tag;
        }
        try {
            String payload = extractPayload(message);
            String actualKey = key != null && !key.isEmpty() ? key : message.messageId();
            var msg = MessageBuilder.withPayload(payload)
                    .setHeader("__KEY__", actualKey)
                    .copyHeaders(message.headers())
                    .build();
            // 默认 3s 超时，防止 broker 抖动长时间阻塞业务线程
            rocketMQTemplate.syncSend(destination, msg, 3000);
        } catch (Exception e) {
            log.error("RocketMQ发送失败，topic={}, tag={}, msgId={}", message.topic(), tag, message.messageId(), e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public MqBackend backend() {
        return MqBackend.ROCKETMQ;
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) return sp.payload();
        if (message instanceof YouYuMqMessage.BytesPayload bp) return new String(bp.payload());
        return "";
    }
}
