package com.youyu.ai.domain.model;

/**
 * 一次会话流式回答的完整结果。
 *
 * @param answer 完整回答全文
 * @param meta   实际调用事实（提供商、模型、单价、用量）
 */
public record ChatRunResult(String answer, ChatRunMeta meta) {
}