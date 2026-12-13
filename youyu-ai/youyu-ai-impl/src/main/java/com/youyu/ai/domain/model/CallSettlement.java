package com.youyu.ai.domain.model;

/**
 * 流式调用的结算快照。
 * <p>
 * 开流前插入的 RUNNING 记录只知道「打算用哪个提供商」；真正结算时可能已经切到降级提供商，
 * 所以结算要把**实际**使用的 {@code providerCode} / {@code model} 一起带回去，
 * 否则账本里的成本（按实际单价算）和提供商（记的是主提供商）会互相矛盾。
 *
 * @param status          终态：{@link AiCallRecord#STATUS_SUCCESS} / {@link AiCallRecord#STATUS_PARTIAL} / {@link AiCallRecord#STATUS_FAIL}
 * @param promptTokens    实际输入 token（涨了就覆盖，为 0 表示厂商没回 usage）
 * @param completionTokens 实际输出 token
 * @param costMicros      成本（微元），按实际提供商单价算
 * @param processingTimeMs 耗时
 * @param providerCode    实际使用的提供商编码
 * @param model           实际使用的模型
 * @param errorCode       失败/中断原因（成功时为 null）
 * @param responseContent 响应正文（受调用日志正文开关控制，可能为 null）
 */
public record CallSettlement(int status, int promptTokens, int completionTokens, long costMicros,
                             long processingTimeMs, String providerCode, String model,
                             String errorCode, String responseContent) {
}
