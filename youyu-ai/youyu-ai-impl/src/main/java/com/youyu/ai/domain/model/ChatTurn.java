package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 会话轮次（一轮助手回答一行，对应 {@code yy_ai_turn}）。
 * <p>
 * {@code id} 直接作为各表的 {@code turn_id}；JSON 字段保持为序列化后的字符串，由应用层装配。
 */
@Getter
public class ChatTurn {

    /** 轮次状态：失败 */
    public static final int STATUS_FAIL = 0;
    /** 轮次状态：成功 */
    public static final int STATUS_SUCCESS = 1;
    /** 轮次状态：运行中 */
    public static final int STATUS_RUNNING = 2;
    /** 轮次状态：部分（流式中断，已保存半截回答或思考） */
    public static final int STATUS_PARTIAL = 3;

    /** 错误码：模型已产出但回答落库失败；此时 Agent 状态已推进，不允许再重试 */
    public static final String ERROR_SAVE_FAILED = "SAVE_FAILED";

    /** 主键 ID，同时作为 yy_ai_message / yy_ai_tool_call 的 turn_id */
    private final Long id;
    /** 所属会话 ID */
    private final Long conversationId;
    /** 所属用户 ID */
    private final Long userId;
    /** 轮次状态：0 失败 / 1 成功 / 2 运行中 / 3 部分 */
    private final int status;
    /** 失败/部分时的错误码或异常类型 */
    private final String errorCode;
    /** 检索规划识别的意图 */
    private final String intent;
    /** 是否需要检索知识库 */
    private final boolean needRetrieval;
    /** 规划器改写后的检索查询 */
    private final String rewrittenQuery;
    /** 规划器提取的关键词 JSON 数组 */
    private final String keywords;
    /** 降级标识（规划/检索降级原因，逗号分隔） */
    private final String degradedCode;
    /** 检索模式（固定 HYBRID，保留字段值） */
    private final String retrievalMode;
    /** 词法检索策略 */
    private final String lexicalStrategy;
    /** 查询分词 JSON 数组 */
    private final String queryTokens;
    /** 向量检索使用的 embedding 模型标识 */
    private final String embeddingModel;
    /** 词法检索是否可用 */
    private final boolean lexicalAvailable;
    /** 向量检索是否可用 */
    private final boolean vectorAvailable;
    /** 检索总耗时（毫秒） */
    private final long retrievalElapsedMs;
    /** 入选切片快照 JSON 数组（含分数、来源、生效时间等） */
    private final String selectedChunks;
    /** 候选切片快照 JSON 数组（不含正文，便于评测） */
    private final String candidateChunks;
    /** 本轮注入上下文快照 JSON（{@link TurnContextSnapshot}：productId、检索范围 kbIds） */
    private final String contextSnapshot;
    /** 链路 TraceId */
    private final String traceId;
    /** 创建时间（仅持久层恢复的记录有值） */
    private final LocalDateTime createTime;

    public ChatTurn(Long id, Long conversationId, Long userId, int status, String errorCode, String intent,
                    boolean needRetrieval, String rewrittenQuery, String keywords, String degradedCode,
                    String retrievalMode, String lexicalStrategy, String queryTokens, String embeddingModel,
                    boolean lexicalAvailable, boolean vectorAvailable, long retrievalElapsedMs,
                    String selectedChunks, String candidateChunks, String contextSnapshot, String traceId) {
        this(id, conversationId, userId, status, errorCode, intent, needRetrieval, rewrittenQuery, keywords,
                degradedCode, retrievalMode, lexicalStrategy, queryTokens, embeddingModel, lexicalAvailable,
                vectorAvailable, retrievalElapsedMs, selectedChunks, candidateChunks, contextSnapshot, traceId, null);
    }

    public ChatTurn(Long id, Long conversationId, Long userId, int status, String errorCode, String intent,
                    boolean needRetrieval, String rewrittenQuery, String keywords, String degradedCode,
                    String retrievalMode, String lexicalStrategy, String queryTokens, String embeddingModel,
                    boolean lexicalAvailable, boolean vectorAvailable, long retrievalElapsedMs,
                    String selectedChunks, String candidateChunks, String contextSnapshot, String traceId,
                    LocalDateTime createTime) {
        this.id = id;
        this.conversationId = conversationId;
        this.userId = userId;
        this.status = status;
        this.errorCode = errorCode;
        this.intent = intent;
        this.needRetrieval = needRetrieval;
        this.rewrittenQuery = rewrittenQuery;
        this.keywords = keywords;
        this.degradedCode = degradedCode;
        this.retrievalMode = retrievalMode;
        this.lexicalStrategy = lexicalStrategy;
        this.queryTokens = queryTokens;
        this.embeddingModel = embeddingModel;
        this.lexicalAvailable = lexicalAvailable;
        this.vectorAvailable = vectorAvailable;
        this.retrievalElapsedMs = retrievalElapsedMs;
        this.selectedChunks = selectedChunks;
        this.candidateChunks = candidateChunks;
        this.contextSnapshot = contextSnapshot;
        this.traceId = traceId;
        this.createTime = createTime;
    }
}
