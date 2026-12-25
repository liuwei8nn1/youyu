package com.youyu.ai.infrastructure.external.adapter.agent;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单次会话执行内的摘要调用计量：摘要 Hook 同步调用一次模型，产生的 token 会累加到本轮
 * {@code ChatRunMeta}，与正文调用一起进入调用账本，避免额外成本漏记。
 */
final class SummaryUsageTracker {

    private final AtomicInteger promptTokens = new AtomicInteger();
    private final AtomicInteger completionTokens = new AtomicInteger();
    private final AiTurnRecorder recorder;
    private final String providerCode;
    private final String model;
    private final int inputPricePer1k;
    private final int outputPricePer1k;
    private volatile boolean summaryFailed;

    SummaryUsageTracker() {
        this(null, null, null, 0, 0);
    }

    SummaryUsageTracker(AiTurnRecorder recorder, String providerCode, String model,
                        int inputPricePer1k, int outputPricePer1k) {
        this.recorder = recorder;
        this.providerCode = providerCode;
        this.model = model;
        this.inputPricePer1k = inputPricePer1k;
        this.outputPricePer1k = outputPricePer1k;
    }

    void record(Integer prompt, Integer completion) {
        record(prompt, completion, 0L);
    }

    void record(Integer prompt, Integer completion, long elapsedMs) {
        if (prompt != null && prompt > 0) {
            promptTokens.addAndGet(prompt);
        }
        if (completion != null && completion > 0) {
            completionTokens.addAndGet(completion);
        }
        if (recorder != null) {
            recorder.recordSummaryCall(providerCode, model, prompt == null ? 0 : prompt,
                    completion == null ? 0 : completion, inputPricePer1k, outputPricePer1k, elapsedMs);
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