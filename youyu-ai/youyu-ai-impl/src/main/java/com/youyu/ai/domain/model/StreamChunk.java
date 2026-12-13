package com.youyu.ai.domain.model;

import jakarta.annotation.Nullable;

/**
 * 流式返回的一个文本片段。
 * <p>
 * 领域层只看到「片段文本」与「本片段携带的 usage（末块可能有）」，不依赖 Reactor / Spring AI 类型。
 * usage 为 null 表示该块没回 token 统计，由网关侧边转发边累加兜底。
 *
 * @param text          片段文本（可空：末块可能只有 usage 没有内容）
 * @param promptTokens  本块输入 token（可空）
 * @param completionTokens 本块输出 token（可空）
 */
public record StreamChunk(String text, @Nullable Integer promptTokens, @Nullable Integer completionTokens) {

    /** 纯文本片段（不带 usage） */
    public static StreamChunk text(String text) {
        return new StreamChunk(text, null, null);
    }

    /** 末块：带 usage，文本可空 */
    public static StreamChunk usage(String text, Integer promptTokens, Integer completionTokens) {
        return new StreamChunk(text == null ? "" : text, promptTokens, completionTokens);
    }

    public boolean hasText() {
        return text != null && !text.isEmpty();
    }
}
