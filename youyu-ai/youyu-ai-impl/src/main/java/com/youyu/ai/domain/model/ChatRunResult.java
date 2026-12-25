package com.youyu.ai.domain.model;

import java.util.List;

/**
 * 一次会话流式回答的完整结果。
 *
 * @param answer     完整回答全文
 * @param reasoning  本轮累计思考内容（可为空字符串）
 * @param toolCalls  本轮工具调用明细（按 callIndex 升序；无工具时为空）
 * @param modelCalls   本轮每次模型调用的事实快照（按调用顺序；无采集时为空）
 * @param meta         本轮聚合事实（提供商、模型、单价、用量合计）
 * @param summaryCalls 本轮会话摘要调用的事实快照（无摘要时为空）
 */
public record ChatRunResult(String answer, String reasoning, List<AiToolCall> toolCalls,
                            List<ModelCallUsage> modelCalls, ChatRunMeta meta,
                            List<ModelCallUsage> summaryCalls) {

    public ChatRunResult(String answer, ChatRunMeta meta) {
        this(answer, "", List.of(), List.of(), meta, List.of());
    }

    public ChatRunResult(String answer, String reasoning, List<AiToolCall> toolCalls,
                         List<ModelCallUsage> modelCalls, ChatRunMeta meta) {
        this(answer, reasoning, toolCalls, modelCalls, meta, List.of());
    }
}