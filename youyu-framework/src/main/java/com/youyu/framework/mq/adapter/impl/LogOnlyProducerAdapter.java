package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import lombok.extern.slf4j.Slf4j;

/**
 * 仅打日志的 MQ 生产者适配器（本地无 Redis 兜底）。
 * <p>
 * 开发/测试环境没有 Redis 时可用，消息不会被真正投递，仅控制台可见。
 * 适合"只想跑通业务流程、不关心消息是否被消费"的场景。
 */
@Slf4j
public class LogOnlyProducerAdapter implements MqProducerAdapter {

    @Override
    public void doSend(YouYuMqMessage message, String tag, String key) {
        log.info("[MQ-LogOnly] SEND  topic={}, tag={}, msgId={}, key={}, payload={}",
                message.topic(), tag, message.messageId(), key, extractPayload(message));
    }

    @Override
    public MqBackend backend() {
        return MqBackend.LOG_ONLY;
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) return truncate(sp.payload(), 200);
        if (message instanceof YouYuMqMessage.BytesPayload bp) return truncate(new String(bp.payload()), 200);
        return "";
    }

    private String truncate(String s, int max) {
        return (s == null || s.length() <= max) ? s : s.substring(0, max) + "...";
    }
}
