package com.youyu.ai.domain.model;

/**
 * 一次模型调用的实际事实快照：提供商、模型、计价单价与用量。
 * <p>
 * 正常返回与流式中断异常都携带它：结算账本时直接按快照算成本，
 * 不再回查可能已经变更的提供商配置。
 *
 * @param providerCode     实际使用的提供商编码
 * @param model            实际使用的模型编码
 * @param inputPricePer1k  输入单价（分/千 token）
 * @param outputPricePer1k 输出单价（分/千 token）
 * @param promptTokens     本轮输入 token 合计（含摘要调用）
 * @param completionTokens 本轮输出 token 合计（含摘要调用）
 */
public record ChatRunMeta(String providerCode, String model, int inputPricePer1k, int outputPricePer1k,
                          int promptTokens, int completionTokens) {

    /** 按快照单价计算成本（微元）；单价单位「分/千 token」 */
    public long costMicros() {
        return AiCallRecord.costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k);
    }
}