package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 会话轮次追踪 VO：一轮助手回答的完整快照（消息、检索规划、工具调用、模型调用账本）。
 */
@Data
public class AiTurnTraceVO {

    /** yy_ai_turn.id，同时是消息 / 工具调用 / 调用账本的 turn_id */
    private Long id;
    private Long conversationId;
    private Long userId;
    /** 0-失败 1-成功 2-运行中 3-部分 */
    private Integer status;
    private String errorCode;

    /** 检索规划 */
    private String intent;
    private Integer needRetrieval;
    private String rewrittenQuery;
    /** 规划器关键词 JSON 文本 */
    private String keywords;
    private String degradedCode;
    private LocalDateTime createTime;

    /** 检索执行快照 */
    private String retrievalMode;
    private String lexicalStrategy;
    /** 实际 query 词元 JSON 文本 */
    private String queryTokens;
    private String embeddingModel;
    private Integer lexicalAvailable;
    private Integer vectorAvailable;
    private Long retrievalElapsedMs;
    /** 实际注入模型的片段完整快照 JSON 文本 */
    private String selectedChunks;
    /** 候选与融合明细 JSON 文本 */
    private String candidateChunks;
    /** 本轮注入上下文快照 JSON 文本（productId、检索范围 kbIds） */
    private String contextSnapshot;
    private String traceId;

    /** 本轮用户提问消息 */
    private MessageVO userMessage;
    /** 本轮助手回答消息（含思考内容） */
    private MessageVO assistantMessage;
    /** 本轮全部工具调用（完整入参/结果，不截断） */
    private List<ToolCallVO> toolCalls;
    /** 本轮全部模型调用账本（按调用顺序） */
    private List<AiCallRecordVO> callRecords;
}