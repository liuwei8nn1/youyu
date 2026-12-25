package com.youyu.ai.domain.model;

/**
 * 一次 AI 调用的归属上下文。
 * <p>
 * 会话内的 chat / plan / query-embedding 调用共用同一组 {@code conversationId + turnId}；
 * 非会话调用（润色、生成、知识库 ingest 等）统一使用 {@link #NONE}，落库为 0。
 *
 * @param conversationId 所属会话 ID；0 = 非会话调用
 * @param turnId         所属轮次 ID（yy_ai_turn.id）；0 = 非会话调用
 */
public record AiCallContext(Long conversationId, Long turnId) {

    public static final AiCallContext NONE = new AiCallContext(0L, 0L);

    public AiCallContext {
        conversationId = conversationId == null ? 0L : conversationId;
        turnId = turnId == null ? 0L : turnId;
    }

    public static AiCallContext of(Long conversationId, Long turnId) {
        return new AiCallContext(conversationId, turnId);
    }
}