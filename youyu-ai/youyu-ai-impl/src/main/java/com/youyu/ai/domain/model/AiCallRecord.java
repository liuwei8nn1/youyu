package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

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

    /** 主键 ID（仅持久层恢复的记录有值） */
    private final Long id;
    /** 创建时间（仅持久层恢复的记录有值） */
    private final LocalDateTime createTime;
    /** 所属会话 ID；0 = 非会话调用 */
    private final Long conversationId;
    /** 所属轮次 ID（yy_ai_turn.id）；0 = 非会话调用 */
    private final Long turnId;
    /** 用户 ID；null 表示匿名，落库时写 0 */
    private final Long userId;
    /** 场景编码（如 PRODUCT_QA / PRODUCT_DESC） */
    private final String sceneCode;
    /** 实际使用的提供商编码 */
    private final String providerCode;
    /** 调用类型：chat / summary / plan / embedding / polish / generate */
    private final String callType;
    /** 实际使用的模型编码 */
    private final String model;
    /** 输入 token 数 */
    private final int promptTokens;
    /** 输出 token 数 */
    private final int completionTokens;
    /** 成本（微元，1e-6 元） */
    private final long costMicros;
    /** 是否成功（仅 success/fail 两个终态使用） */
    private final boolean success;
    /** 调用状态：0失败 1成功 2运行中 3部分（流式）；isSuccess 仅由 success/fail 两个终态使用 */
    private final int status;
    /** 失败/部分时的错误码或异常类型 */
    private final String errorCode;
    /** 调用耗时（毫秒） */
    private final long processingTimeMs;
    /** 请求正文（默认不记录；开启后按长度截断） */
    private final String requestContent;
    /** 响应正文（默认不记录；开启后按长度截断） */
    private final String responseContent;
    /** 链路 TraceId */
    private final String traceId;

    private AiCallRecord(AiCallContext context, Long userId, String sceneCode, String providerCode, String callType,
                         String model, int promptTokens, int completionTokens, long costMicros, boolean success,
                         int status, String errorCode, long processingTimeMs, String requestContent,
                         String responseContent, String traceId) {
        this(null, null, context, userId, sceneCode, providerCode, callType, model, promptTokens,
                completionTokens, costMicros, success, status, errorCode, processingTimeMs,
                requestContent, responseContent, traceId);
    }

    private AiCallRecord(Long id, LocalDateTime createTime, AiCallContext context, Long userId, String sceneCode,
                         String providerCode, String callType, String model, int promptTokens, int completionTokens,
                         long costMicros, boolean success, int status, String errorCode, long processingTimeMs,
                         String requestContent, String responseContent, String traceId) {
        AiCallContext safeContext = context == null ? AiCallContext.NONE : context;
        this.id = id;
        this.createTime = createTime;
        this.conversationId = safeContext.conversationId();
        this.turnId = safeContext.turnId();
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

    public static AiCallRecord success(AiCallContext context, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, int promptTokens, int completionTokens,
                                       int inputPricePer1k, int outputPricePer1k, long processingTimeMs,
                                       String requestContent, String responseContent, String traceId) {
        return new AiCallRecord(context, userId, sceneCode, providerCode, callType, model, promptTokens,
                completionTokens, costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k),
                true, STATUS_SUCCESS, null, processingTimeMs, requestContent, responseContent, traceId);
    }

    public static AiCallRecord failure(AiCallContext context, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, String errorCode, long processingTimeMs,
                                       String requestContent, String traceId) {
        return new AiCallRecord(context, userId, sceneCode, providerCode, callType, model, 0, 0, 0L, false,
                STATUS_FAIL, errorCode, processingTimeMs, requestContent, null, traceId);
    }

    /**
     * 失败但已产生 token 消耗（如批量 embedding 中途失败）：保留已成功批次的 promptTokens 与成本，避免账本漏记。
     */
    public static AiCallRecord failureWithUsage(AiCallContext context, Long userId, String sceneCode,
                                                String providerCode, String callType, String model,
                                                int promptTokens, int inputPricePer1k, String errorCode,
                                                long processingTimeMs, String traceId) {
        return failureWithUsage(context, userId, sceneCode, providerCode, callType, model, promptTokens, 0,
                inputPricePer1k, 0, errorCode, processingTimeMs, traceId);
    }

    /**
     * 失败但已产生输入/输出 token 消耗（如工具循环中间某次模型调用失败）：
     * 保留已产生的用量与成本，避免账本漏记。
     */
    public static AiCallRecord failureWithUsage(AiCallContext context, Long userId, String sceneCode,
                                                String providerCode, String callType, String model,
                                                int promptTokens, int completionTokens,
                                                int inputPricePer1k, int outputPricePer1k, String errorCode,
                                                long processingTimeMs, String traceId) {
        return new AiCallRecord(context, userId, sceneCode, providerCode, callType, model, promptTokens,
                completionTokens, costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k),
                false, STATUS_FAIL, errorCode, processingTimeMs, null, null, traceId);
    }

    /** 流式中断但已产生 token 消耗（输出后断流）：状态 PARTIAL，保留已产生的用量与成本 */
    public static AiCallRecord partialWithUsage(AiCallContext context, Long userId, String sceneCode,
                                                String providerCode, String callType, String model,
                                                int promptTokens, int completionTokens,
                                                int inputPricePer1k, int outputPricePer1k, String errorCode,
                                                long processingTimeMs, String traceId) {
        return new AiCallRecord(context, userId, sceneCode, providerCode, callType, model, promptTokens,
                completionTokens, costMicros(promptTokens, completionTokens, inputPricePer1k, outputPricePer1k),
                false, STATUS_PARTIAL, errorCode, processingTimeMs, null, null, traceId);
    }

    /** 流式开流前插入：状态 RUNNING，未结算 token */
    public static AiCallRecord running(AiCallContext context, Long userId, String sceneCode, String providerCode,
                                       String callType, String model, String requestContent, String traceId) {
        return new AiCallRecord(context, userId, sceneCode, providerCode, callType, model, 0, 0, 0L, false,
                STATUS_RUNNING, null, 0L, requestContent, null, traceId);
    }

    /**
     * 从持久层恢复调用记录（管理端只读观测用）。
     * <p>
     * 恢复时保留落库的 status 与原始 token/成本，不重新推导，避免把历史运行态或失败记录改写成成功。
     */
    public static AiCallRecord restore(Long id, LocalDateTime createTime,
                                       Long conversationId, Long turnId, Long userId, String sceneCode,
                                       String providerCode, String callType, String model,
                                       int promptTokens, int completionTokens, long costMicros,
                                       int status, String errorCode, long processingTimeMs,
                                       String requestContent, String responseContent, String traceId) {
        boolean success = status == STATUS_SUCCESS;
        return new AiCallRecord(id, createTime, AiCallContext.of(conversationId, turnId), userId, sceneCode,
                providerCode, callType, model, promptTokens, completionTokens, costMicros, success, status,
                errorCode, processingTimeMs, requestContent, responseContent, traceId);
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