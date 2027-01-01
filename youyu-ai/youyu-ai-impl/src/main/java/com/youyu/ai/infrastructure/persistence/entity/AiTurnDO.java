package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 会话轮次持久化对象（对应 {@code yy_ai_turn}）。
 * <p>
 * JSONB 列用 {@code String} 承载，字段上挂 {@link JsonbStringTypeHandler} 负责 jsonb ↔ 文本转换。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "yy_ai_turn", autoResultMap = true)
public class AiTurnDO extends BaseDO {

    public static final String CONVERSATION_ID = "conversation_id";
    public static final String USER_ID = "user_id";
    public static final String STATUS = "status";
    public static final String ERROR_CODE = "error_code";
    public static final String INTENT = "intent";
    public static final String NEED_RETRIEVAL = "need_retrieval";
    public static final String REWRITTEN_QUERY = "rewritten_query";
    public static final String KEYWORDS = "keywords";
    public static final String DEGRADED_CODE = "degraded_code";
    public static final String RETRIEVAL_MODE = "retrieval_mode";
    public static final String LEXICAL_STRATEGY = "lexical_strategy";
    public static final String QUERY_TOKENS = "query_tokens";
    public static final String EMBEDDING_MODEL = "embedding_model";
    public static final String LEXICAL_AVAILABLE = "lexical_available";
    public static final String VECTOR_AVAILABLE = "vector_available";
    public static final String RETRIEVAL_ELAPSED_MS = "retrieval_elapsed_ms";
    public static final String SELECTED_CHUNKS = "selected_chunks";
    public static final String CANDIDATE_CHUNKS = "candidate_chunks";
    public static final String CONTEXT_SNAPSHOT = "context_snapshot";
    public static final String RETRY_COUNT = "retry_count";
    public static final String TRACE_ID = "trace_id";

    @Serial
    private static final long serialVersionUID = 1L;

    /** 所属会话 ID */
    private Long conversationId;
    /** 所属用户 ID */
    private Long userId;
    /** 轮次状态：0-失败，1-成功，2-运行中，3-部分（流式中断） */
    private Integer status;
    /** 失败/部分时的错误码或异常类型 */
    private String errorCode;
    /** 检索规划识别的意图 */
    private String intent;
    /** 是否需要检索：0-否，1-是 */
    private Integer needRetrieval;
    /** 规划器改写后的检索查询 */
    private String rewrittenQuery;
    /** 规划器提取的关键词 JSON 数组 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String keywords;
    /** 降级标识（规划/检索降级原因，逗号分隔） */
    private String degradedCode;
    /** 检索模式（固定 HYBRID） */
    private String retrievalMode;
    /** 词法检索策略 */
    private String lexicalStrategy;
    /** 查询分词 JSON 数组 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String queryTokens;
    /** 向量检索使用的 embedding 模型标识 */
    private String embeddingModel;
    /** 词法检索是否可用：0-否，1-是 */
    private Integer lexicalAvailable;
    /** 向量检索是否可用：0-否，1-是 */
    private Integer vectorAvailable;
    /** 检索总耗时（毫秒） */
    private Long retrievalElapsedMs;
    /** 入选切片快照 JSON 数组 */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String selectedChunks;
    /** 候选切片快照 JSON 数组（不含正文） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String candidateChunks;
    /** 本轮注入上下文快照 JSON（productId、检索范围 kbIds 等） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String contextSnapshot;
    /** 已重试次数（失败后复用同一轮次重试，单轮最多 5 次） */
    private Integer retryCount;
    /** 链路 TraceId */
    private String traceId;
}