package com.youyu.ai.infrastructure.external.adapter.graph;

/**
 * 模型流在吐字之后中断（超时、断连、SSE 回调失败等）。
 * <p>
 * 吐过字的失败不能再降级重试（用户已经看到半截），但账本结算需要现场：
 * 用户实际看到的半截回答、实际用的提供商、已经拿到的 usage。
 * 这些都在图节点内部，外层的 state 在异常路径上不保证可读，
 * 所以用异常把它们带出来，由应用层结算 PARTIAL 时取用。
 */
public final class AiStreamAbortedException extends RuntimeException {

    private final String answer;
    private final String usedProviderCode;
    private final int promptTokens;
    private final int completionTokens;

    public AiStreamAbortedException(String answer, String usedProviderCode,
                                    int promptTokens, int completionTokens, Throwable cause) {
        super("AI 流式回答在吐字后中断: provider=" + usedProviderCode, cause);
        this.answer = answer;
        this.usedProviderCode = usedProviderCode;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
    }

    /** 用户已经看到的半截回答 */
    public String getAnswer() {
        return answer;
    }

    /** 实际使用的提供商编码（可能已降级） */
    public String getUsedProviderCode() {
        return usedProviderCode;
    }

    public int getPromptTokens() {
        return promptTokens;
    }

    public int getCompletionTokens() {
        return completionTokens;
    }
}