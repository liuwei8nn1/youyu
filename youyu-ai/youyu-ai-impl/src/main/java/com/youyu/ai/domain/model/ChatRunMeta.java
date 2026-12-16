package com.youyu.ai.domain.model;

/**
 * 一次模型调用的实际事实快照：提供商、模型、计价单价与用量。
 * <p>
 * 正常返回与流式中断异常都携带它：结算账本时直接按快照算成本，
 * 不再回查可能已经变更的提供商配置。
 */
public record ChatRunMeta(String providerCode, String model, int inputPricePer1k, int outputPricePer1k,
                          int promptTokens, int completionTokens) {

    /** 按快照单价计算成本（微元）；单价单位「分/千 token」 */
    public long costMicros() {
        return AiCallRecord.costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k);
    }
}