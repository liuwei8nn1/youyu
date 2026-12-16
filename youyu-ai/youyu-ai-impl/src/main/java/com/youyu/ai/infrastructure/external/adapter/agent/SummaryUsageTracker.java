package com.youyu.ai.infrastructure.external.adapter.agent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单次会话执行内的摘要调用计量：摘要 Hook 同步调用一次模型，产生的 token 会累加到本轮
 * {@code ChatRunMeta}，与正文调用一起进入调用账本，避免额外成本漏记。
 */
final class SummaryUsageTracker {

    private final AtomicInteger promptTokens = new AtomicInteger();
    private final AtomicInteger completionTokens = new AtomicInteger();
    private volatile boolean summaryFailed;

    void record(Integer prompt, Integer completion) {
        if (prompt != null && prompt > 0) {
            promptTokens.addAndGet(prompt);
        }
        if (completion != null && completion > 0) {
            completionTokens.addAndGet(completion);
        }
    }

    void markFailed() {
        this.summaryFailed = true;
    }

    void clearFailure() {
        this.summaryFailed = false;
    }

    boolean summaryFailed() {
        return summaryFailed;
    }

    int promptTokens() {
        return promptTokens.get();
    }

    int completionTokens() {
        return completionTokens.get();
    }
}