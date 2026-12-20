package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * 一次 AI 调用的账本记录（领域值对象）。
 * <p>
 * 事实来源是模型返回的 {@code usage}，不再按字符数估算；
 * 成本用「微元」整数存储，避免浮点误差：1 微元 = 1e-6 元。
 * <p>
 * 单价单位是「分/千 token」：1 token 的成本 = 单价 / 1000 分 = 单价 × 10 微元，
 * 因此 {@code costMicros = (prompt × 输入单价 + completion × 输出单价) × 10}，全程整数。
 */
@Getter
public class AiCallRecord {

    /** 调用状态：失败 */
    public static final int STATUS_FAIL = 0;
    /** 调用状态：成功（完整返回） */
    public static final int STATUS_SUCCESS = 1;
    /** 调用状态：运行中（流式开流前插入，未结算） */
    public static final int STATUS_RUNNING = 2;
    /** 调用状态：部分返回（流式客户端中断，已计数已发出 token） */
    public static final int STATUS_PARTIAL = 3;

    /** 单次调用唯一标识，用于把日志、记录串起来 */
    private final String requestId;
    /** 用户 ID；null 表示匿名，落库时写 0（唯一索引里 NULL 互不相等，不能用 null） */
    private final Long userId;
    private final String sceneCode;
    private final String providerCode;
    private final String callType;
    private final String model;
    private final int promptTokens;
    private final int completionTokens;
    private final long costMicros;
    private final boolean success;
    /** 调用状态：0失败 1成功 2运行中 3部分（流式）；isSuccess 仅由 success/fail 两个终态使用 */
    private final int status;
    private final String errorCode;
    private final long processingTimeMs;
    /** 默认不记录正文；开启后按长度截断 */
    private final String requestContent;
    private final String responseContent;
    private final String traceId;

    private AiCallRecord(String requestId, Long userId, String sceneCode, String providerCode, String callType,
                         String model, int promptTokens, int completionTokens, long costMicros, boolean success,
                         int status, String errorCode, long processingTimeMs, String requestContent,
                         String responseContent, String traceId) {
        this.requestId = requestId;
        this.userId = userId;
        this.sceneCode = sceneCode;
        this.providerCode = providerCode;
        this.callType = callType;
        this.model = model;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.costMicros = costMicros;
        this.success = success;
        this.status = status;
        this.errorCode = errorCode;
        this.processingTimeMs = processingTimeMs;
        this.requestContent = requestContent;
        this.responseContent = responseContent;
        this.traceId = traceId;
    }

    public static AiCallRecord success(String requestId, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, int promptTokens, int completionTokens,
                                       int inputPricePer1k, int outputPricePer1k, long processingTimeMs,
                                       String requestContent, String responseContent, String traceId) {
        return new AiCallRecord(requestId, userId, sceneCode, providerCode, callType, model, promptTokens,
                completionTokens, costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k),
                true, STATUS_SUCCESS, null, processingTimeMs, requestContent, responseContent, traceId);
    }

    public static AiCallRecord failure(String requestId, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, String errorCode, long processingTimeMs,
                                       String requestContent, String traceId) {
        return new AiCallRecord(requestId, userId, sceneCode, providerCode, callType, model, 0, 0, 0L, false,
                STATUS_FAIL, errorCode, processingTimeMs, requestContent, null, traceId);
    }

    /**
     * 失败但已产生 token 消耗（如批量 embedding 中途失败）：保留已成功批次的 promptTokens 与成本，避免账本漏记。
     */
    public static AiCallRecord failureWithUsage(String requestId, Long userId, String sceneCode, String providerCode,
                                                String callType, String model, int promptTokens,
                                                int inputPricePer1k, String errorCode, long processingTimeMs,
                                                String traceId) {
        return new AiCallRecord(requestId, userId, sceneCode, providerCode, callType, model, promptTokens, 0,
                costMicros(promptTokens, 0, inputPricePer1k, 0), false, STATUS_FAIL, errorCode, processingTimeMs,
                null, null, traceId);
    }

    /** 流式开流前插入：状态 RUNNING，未结算 token */
    public static AiCallRecord running(String requestId, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, String requestContent, String traceId) {
        return new AiCallRecord(requestId, userId, sceneCode, providerCode, callType, model, 0, 0, 0L, false,
                STATUS_RUNNING, null, 0L, requestContent, null, traceId);
    }

    /** 成本（微元）；单价为「分/千 token」 */
    public static long costMicros(int promptTokens, int completionTokens, int inputPricePer1k, int outputPricePer1k) {
        // 先转 long 再乘：token 数与单价相乘在极端配置下会溢出 int
        return (promptTokens * (long) inputPricePer1k + completionTokens * (long) outputPricePer1k) * 10L;
    }

    /** 供接口回显的 token 数：模型没返回 usage 时为 0，不伪造估算值 */
    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
