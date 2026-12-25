package com.youyu.ai.infrastructure.external.adapter.agent;

import java.util.Locale;

/**
 * 厂商流式思考内容的返回口径。
 */
enum ReasoningMode {

    /** 每个 chunk 返回当前累计全文 */
    CUMULATIVE,

    /** 每个 chunk 只返回新增片段 */
    DELTA;

    static ReasoningMode parse(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return valueOf(normalized.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}