package com.youyu.framework.mq.enhancer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.exception.MqSendException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 消息序列化/反序列化工具
 * <p>
 * 统一的编解码入口，封装 Jackson。消息体默认 String 形式（JSON），
 * 跨 adapter 边界时用 StringPayload 传递。
 */
public class MessageConverter {

    private final ObjectMapper objectMapper;

    public MessageConverter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** 对象 → JSON 字符串 */
    public String toJson(Object obj) {
        if (obj == null) return "";
        if (obj instanceof String s) return s;
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            throw new MqSendException("消息序列化失败：" + e.getMessage(), e);
        }
    }

    /** JSON 字符串 → 单个对象 */
    public <T> T fromJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("消息反序列化失败：" + e.getMessage(), e);
        }
    }

    /** JSON 字符串 → List<T>（批量消费 Handler 参数） */
    public <T> List<T> fromJsonList(String json, Class<T> elementType) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, elementType));
        } catch (JsonProcessingException e) {
            throw new RuntimeException("批量消息反序列化失败：" + e.getMessage(), e);
        }
    }

    /** 创建 StringPayload（默认消息类型） */
    public YouYuMqMessage.StringPayload buildStringPayload(String topic, Object payload, String messageId,
                                                           Map<String, String> headers) {
        String json = toJson(payload);
        return new YouYuMqMessage.StringPayload(messageId, topic,
                headers != null ? headers : Map.of(), json);
    }
}
