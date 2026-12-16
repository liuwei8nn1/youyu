package com.youyu.ai.domain.model;

/**
 * 模型流在吐字之后中断（超时、断连等）。
 * <p>
 * 吐过字的失败不能再降级重试（用户已经看到半截），但账本结算需要现场：
 * 用户实际看到的半截回答、实际使用的提供商与模型、已经拿到的 usage 与计价快照。
 * 这些事实在异常里带出，由应用层按 PARTIAL 结算。
 */
public final class AiStreamAbortedException extends RuntimeException {

    private final String answer;
    private final ChatRunMeta meta;

    public AiStreamAbortedException(String answer, ChatRunMeta meta, Throwable cause) {
        super("AI 流式回答在吐字后中断: provider=" + meta.providerCode(), cause);
        this.answer = answer;
        this.meta = meta;
    }

    /** 已经产生的半截回答 */
    public String getAnswer() {
        return answer;
    }

    /** 本次调用的实际事实（提供商、模型、单价、用量） */
    public ChatRunMeta getMeta() {
        return meta;
    }
}