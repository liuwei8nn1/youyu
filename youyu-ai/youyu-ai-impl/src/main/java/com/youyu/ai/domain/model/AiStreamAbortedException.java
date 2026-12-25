package com.youyu.ai.domain.model;

import java.util.List;

/**
 * 模型流在吐字之后中断（超时、断连等）。
 * <p>
 * 吐过字或思考内容后不能再降级重试（用户已经看到半截），但账本结算需要现场：
 * 用户实际看到的半截回答/思考、实际使用的提供商与模型、已经拿到的 usage 与计价快照。
 * 这些事实在异常里带出，由应用层按 PARTIAL 结算。
 */
public final class AiStreamAbortedException extends RuntimeException {

    /** 已经产生的半截回答 */
    private final String answer;
    /** 已经产生的思考内容 */
    private final String reasoning;
    /** 已经产生的工具调用明细 */
    private final List<AiToolCall> toolCalls;
    /** 本次调用的模型调用事实 */
    private final List<ModelCallUsage> modelCalls;
    /** 本次调用的摘要调用事实 */
    private final List<ModelCallUsage> summaryCalls;
    /** 本次调用的实际事实（提供商、模型、单价、用量） */
    private final ChatRunMeta meta;

    public AiStreamAbortedException(String answer, ChatRunMeta meta, Throwable cause) {
        this(answer, "", List.of(), List.of(), List.of(), meta, cause);
    }

    public AiStreamAbortedException(String answer, String reasoning, List<AiToolCall> toolCalls,
                                    List<ModelCallUsage> modelCalls, ChatRunMeta meta, Throwable cause) {
        this(answer, reasoning, toolCalls, modelCalls, List.of(), meta, cause);
    }

    public AiStreamAbortedException(String answer, String reasoning, List<AiToolCall> toolCalls,
                                    List<ModelCallUsage> modelCalls, List<ModelCallUsage> summaryCalls,
                                    ChatRunMeta meta, Throwable cause) {
        super("AI 流式回答在输出后中断: provider=" + meta.providerCode(), cause);
        this.answer = answer == null ? "" : answer;
        this.reasoning = reasoning == null ? "" : reasoning;
        this.toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        this.modelCalls = modelCalls == null ? List.of() : List.copyOf(modelCalls);
        this.summaryCalls = summaryCalls == null ? List.of() : List.copyOf(summaryCalls);
        this.meta = meta;
    }

    /** 已经产生的半截回答 */
    public String getAnswer() {
        return answer;
    }

    /** 已经产生的思考内容 */
    public String getReasoning() {
        return reasoning;
    }

    /** 已经产生的工具调用明细 */
    public List<AiToolCall> getToolCalls() {
        return toolCalls;
    }

    /** 本次调用的模型调用事实 */
    public List<ModelCallUsage> getModelCalls() {
        return modelCalls;
    }

    /** 本次调用的会话摘要调用事实 */
    public List<ModelCallUsage> getSummaryCalls() {
        return summaryCalls;
    }

    /** 本次调用的实际事实（提供商、模型、单价、用量） */
    public ChatRunMeta getMeta() {
        return meta;
    }
}