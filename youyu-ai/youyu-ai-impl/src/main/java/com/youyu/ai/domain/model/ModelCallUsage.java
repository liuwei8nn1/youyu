package com.youyu.ai.domain.model;

/**
 * 单次模型调用的事实快照（供应用层写多条 {@code yy_ai_call_record}）。
 *
 * @param providerCode     实际使用的提供商编码
 * @param model            实际使用的模型编码
 * @param promptTokens     输入 token 数
 * @param completionTokens 输出 token 数
 * @param inputPricePer1k  输入单价（分/千 token）
 * @param outputPricePer1k 输出单价（分/千 token）
 * @param processingTimeMs 调用耗时（毫秒）
 * @param success          本次调用是否成功
 * @param errorCode        失败/中断时的错误码或异常类型
 */
public record ModelCallUsage(String providerCode, String model, int promptTokens, int completionTokens,
                             int inputPricePer1k, int outputPricePer1k, long processingTimeMs,
                             boolean success, String errorCode) {

    public long costMicros() {
        return AiCallRecord.costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k);
    }
}