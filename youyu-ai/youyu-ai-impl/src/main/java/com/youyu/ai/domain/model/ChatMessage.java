package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 会话消息领域模型。
 * <p>
 * 消息只存对话内容（正文 / 思考 / 来源 / usage）；本轮注入上下文（商品 ID、检索范围等）
 * 不再落在消息上，而是收拢到同轮 {@code yy_ai_turn.context_snapshot}（见 {@link TurnContextSnapshot}）。
 * 正文存原文（聊天记录是业务数据，不受「调用日志正文」开关影响）；引用来源存结构化 JSON 数组，
 * 由本轮知识库检索填充（无片段时为空数组）。
 */
@Getter
public class ChatMessage {

    /** 用户消息 */
    public static final String ROLE_USER = "user";
    /** 助手消息 */
    public static final String ROLE_ASSISTANT = "assistant";

    /** 主键 ID */
    private final Long id;
    /** 所属会话 ID */
    private final Long conversationId;
    /** 所属用户 ID */
    private final Long userId;
    /** 所属轮次 ID（yy_ai_turn.id）；用户消息与同轮 assistant 消息共用 */
    private final Long turnId;
    /** 角色：user / assistant */
    private final String role;
    /** 消息正文；reasoning-only 的 assistant 消息为空字符串 */
    private final String content;
    /** 思考内容（仅 assistant，可能为空） */
    private final String reasoningContent;
    /** 引用来源 JSON 数组（仅 assistant） */
    private final String sources;
    /** 输入 token（仅 assistant 有值） */
    private final int promptTokens;
    /** 输出 token（仅 assistant 有值） */
    private final int completionTokens;
    /** 本轮处理耗时（毫秒，仅 assistant 有值） */
    private final long processingTimeMs;
    /** 创建时间 */
    private final LocalDateTime createTime;

    public ChatMessage(Long id, Long conversationId, Long userId, Long turnId, String role, String content,
                       String reasoningContent, String sources, int promptTokens,
                       int completionTokens, long processingTimeMs, LocalDateTime createTime) {
        this.id = id;
        this.conversationId = conversationId;
        this.userId = userId;
        this.turnId = turnId;
        this.role = role;
        this.content = content;
        this.reasoningContent = reasoningContent;
        this.sources = sources;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.processingTimeMs = processingTimeMs;
        this.createTime = createTime;
    }

    /** 新建用户消息：与同轮 assistant 消息共用 turnId */
    public static ChatMessage userMessage(Long conversationId, Long userId, Long turnId, String content) {
        return new ChatMessage(null, conversationId, userId, turnId, ROLE_USER, content, null,
                null, 0, 0, 0L, null);
    }

    /** 新建助手消息（带 usage、来源与思考内容） */
    public static ChatMessage assistantMessage(Long conversationId, Long userId, Long turnId, String content,
                                               String reasoningContent, String sources,
                                               int promptTokens, int completionTokens, long processingTimeMs) {
        return new ChatMessage(null, conversationId, userId, turnId, ROLE_ASSISTANT, content, reasoningContent,
                sources, promptTokens, completionTokens, processingTimeMs, null);
    }
}
