package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 调用记录持久化对象（一次调用一行）。
 * <p>
 * 只追加的流水表，继承 {@link BaseDO}（物理删除）：没有修改/删除入口，也不需要逻辑删除。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_call_record")
public class AiCallRecordDO extends BaseDO {

    public static final String CONVERSATION_ID = "conversation_id";
    public static final String TURN_ID = "turn_id";
    public static final String USER_ID = "user_id";
    public static final String SCENE_CODE = "scene_code";
    public static final String CALL_TYPE = "call_type";
    public static final String TRACE_ID = "trace_id";
    public static final String STATUS = "status";
    public static final String ERROR_CODE = "error_code";
    public static final String PROMPT_TOKENS = "prompt_tokens";
    public static final String COMPLETION_TOKENS = "completion_tokens";
    public static final String TOTAL_TOKENS = "total_tokens";
    public static final String COST_MICROS = "cost_micros";
    public static final String PROCESSING_TIME_MS = "processing_time_ms";
    public static final String PROVIDER_CODE = "provider_code";
    public static final String MODEL = "model";
    public static final String REQUEST_CONTENT = "request_content";
    public static final String RESPONSE_CONTENT = "response_content";

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属会话 ID；0 = 非会话调用 */
    private Long conversationId;

    /** 所属轮次 ID（yy_ai_turn.id）；0 = 非会话调用 */
    private Long turnId;

    /** 用户 ID，0 = 匿名 */
    private Long userId;

    /** 场景编码 */
    private String sceneCode;

    /** 实际使用的提供商编码 */
    private String providerCode;

    /** 调用类型：polish / generate / chat / summary / plan / embedding */
    private String callType;

    /** 实际使用的模型 */
    private String model;

    /** 输入 token */
    private Integer promptTokens;

    /** 输出 token */
    private Integer completionTokens;

    /** 总 token */
    private Integer totalTokens;

    /** 成本（微元，1e-6 元） */
    private Long costMicros;

    /** 状态：0-失败，1-成功，2-运行中（流式未结算），3-部分（流式中断） */
    private Integer status;

    /** 失败时的错误码或异常类型 */
    private String errorCode;

    /** 处理耗时（毫秒） */
    private Long processingTimeMs;

    /** 请求内容（默认不记录） */
    private String requestContent;

    /** 响应内容（默认不记录） */
    private String responseContent;

    /** 链路 TraceId */
    private String traceId;
}