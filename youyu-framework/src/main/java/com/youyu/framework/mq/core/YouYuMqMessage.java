package com.youyu.framework.mq.core;

import java.util.Map;

public sealed interface YouYuMqMessage
        permits YouYuMqMessage.StringPayload, YouYuMqMessage.BytesPayload {

    String messageId();
    String topic();
    Map<String, String> headers();

    record StringPayload(
            String messageId,
            String topic,
            Map<String, String> headers,
            String payload
    ) implements YouYuMqMessage {}

    record BytesPayload(
            String messageId,
            String topic,
            Map<String, String> headers,
            byte[] payload
    ) implements YouYuMqMessage {}
}
