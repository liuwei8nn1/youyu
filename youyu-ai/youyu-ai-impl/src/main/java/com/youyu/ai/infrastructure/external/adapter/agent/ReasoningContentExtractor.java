package com.youyu.ai.infrastructure.external.adapter.agent;

import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * 从流式 chunk 中提取推理模型返回的思考增量文本。
 * <p>
 * 不同 provider 的 metadata key 不统一（常见为 reasoningContent / reasoning_content / reasoning / thinking），
 * 这里按优先级取第一个非空值，兼容字符串、字符串列表与嵌套 Map；未命中返回空串。
 */
final class ReasoningContentExtractor {

    private static final List<String> PRIORITY_KEYS = List.of(
            "reasoningContent", "reasoning_content", "reasoning", "thinking", "thinkingContent",
            "thinking_content");

    private ReasoningContentExtractor() {
    }

    /**
     * 按厂商声明的字段优先取值；声明字段没取到时回落到通用扫描。
     *
     * @param reasoningKey 厂商默认或 vendor_params 声明的 metadata key，可为空
     */
    static String extract(ChatResponse response, String reasoningKey) {
        if (response == null) {
            return "";
        }
        if (StringUtils.hasText(reasoningKey)) {
            String declared = extractByKey(response, reasoningKey);
            if (StringUtils.hasText(declared)) {
                return declared;
            }
        }
        return extract(response);
    }

    private static String extractByKey(ChatResponse response, String reasoningKey) {
        if (response.getResult() != null && response.getResult().getOutput() != null
                && response.getResult().getOutput().getMetadata() != null) {
            String text = valueOf(response.getResult().getOutput().getMetadata().get(reasoningKey));
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        if (response.getMetadata() != null) {
            String text = valueOf(response.getMetadata().get(reasoningKey));
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        return "";
    }

    static String extract(ChatResponse response) {
        if (response == null) {
            return "";
        }
        if (response.getResult() != null && response.getResult().getOutput() != null) {
            String text = extractFrom(response.getResult().getOutput().getMetadata());
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        // 部分兼容实现把思考内容放在 ChatResponse.metadata，而不是 AssistantMessage.metadata
        if (response.getMetadata() != null) {
            for (String key : response.getMetadata().keySet()) {
                if (matchesReasoningKey(key)) {
                    String text = valueOf(response.getMetadata().get(key));
                    if (StringUtils.hasText(text)) {
                        return text;
                    }
                }
            }
        }
        return "";
    }

    private static String extractFrom(Map<String, Object> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return "";
        }
        for (String key : PRIORITY_KEYS) {
            String text = valueOf(metadata.get(key));
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        for (Map.Entry<String, Object> entry : metadata.entrySet()) {
            if (matchesReasoningKey(entry.getKey())) {
                String text = valueOf(entry.getValue());
                if (StringUtils.hasText(text)) {
                    return text;
                }
            }
        }
        return "";
    }

    private static boolean matchesReasoningKey(String key) {
        if (!StringUtils.hasText(key) || key.toLowerCase().contains("finish")) {
            return false;
        }
        String lower = key.toLowerCase();
        return lower.contains("reason") || lower.contains("think");
    }

    private static String valueOf(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof CharSequence text) {
            return text.toString();
        }
        if (value instanceof List<?> list) {
            StringBuilder joined = new StringBuilder();
            for (Object item : list) {
                String text = valueOf(item);
                if (StringUtils.hasText(text)) {
                    joined.append(text);
                }
            }
            return joined.toString();
        }
        if (value instanceof Map<?, ?> map) {
            for (String key : PRIORITY_KEYS) {
                String text = valueOf(map.get(key));
                if (StringUtils.hasText(text)) {
                    return text;
                }
            }
        }
        return "";
    }
}