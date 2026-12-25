package com.youyu.ai.domain.model;

import java.util.List;

/**
 * 首段输出前模型执行失败，但本次 attempt 已产生模型调用/摘要调用事实（如已拿到 usage 的失败调用）。
 * <p>
 * 保留原始异常作为 cause（业务异常类型/错误码不变），同时带出账本结算所需的事实，
 * 避免应用层把失败 attempt 的 token 与提供商丢弃。
 */
public final class AiStreamFailedException extends RuntimeException {

    /** 本次调用的实际事实（提供商、模型、单价、用量） */
    private final ChatRunMeta meta;
    /** 本次调用的模型调用事实 */
    private final List<ModelCallUsage> modelCalls;
    /** 本次调用的摘要调用事实 */
    private final List<ModelCallUsage> summaryCalls;

    public AiStreamFailedException(RuntimeException cause, ChatRunMeta meta,
                                   List<ModelCallUsage> modelCalls, List<ModelCallUsage> summaryCalls) {
        super(cause.getMessage(), cause);
        this.meta = meta;
        this.modelCalls = modelCalls == null ? List.of() : List.copyOf(modelCalls);
        this.summaryCalls = summaryCalls == null ? List.of() : List.copyOf(summaryCalls);
    }

    public ChatRunMeta getMeta() {
        return meta;
    }

    public List<ModelCallUsage> getModelCalls() {
        return modelCalls;
    }

    public List<ModelCallUsage> getSummaryCalls() {
        return summaryCalls;
    }

    /** 原始失败原因 */
    public RuntimeException getCauseException() {
        return getCause() instanceof RuntimeException runtime ? runtime : this;
    }
}
