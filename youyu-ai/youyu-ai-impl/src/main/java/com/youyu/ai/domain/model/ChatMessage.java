package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 会话消息领域模型。
 * <p>
 * 每条消息可选携带 {@code productId}：商品上下文按消息生效，同一会话里不同消息可引用不同商品。
 * 正文存原文（聊天记录是业务数据，不受「调用日志正文」开关影响）；引用来源存结构化 JSON 数组，
 * 由本轮知识库检索填充（无片段时为空数组）。
 */
@Getter
public class ChatMessage {

    /** 用户消息 */
    public static final String ROLE_USER = "user";
    /** 助手消息 */
    public static final String ROLE_ASSISTANT = "assistant";

    private final Long id;
    private final Long conversationId;
    private final Long userId;
    private final String role;
    private final String content;
    private final Long productId;
    private final String sources;
    private final int promptTokens;
    private final int completionTokens;
    private final long processingTimeMs;
    private final String requestId;
    private final LocalDateTime createTime;

    public ChatMessage(Long id, Long conversationId, Long userId, String role, String content, Long productId,
                       String sources, int promptTokens, int completionTokens, long processingTimeMs,
                       String requestId, LocalDateTime createTime) {
        this.id = id;
        this.conversationId = conversationId;
        this.userId = userId;
        this.role = role;
        this.content = content;
        this.productId = productId;
        this.sources = sources;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.processingTimeMs = processingTimeMs;
        this.requestId = requestId;
        this.createTime = createTime;
    }

    /** 新建用户消息：关联本次调用 requestId，删会话时首段输出前失败的调用也能清正文 */
    public static ChatMessage userMessage(Long conversationId, Long userId, String content, Long productId,
                                          String requestId) {
        return new ChatMessage(null, conversationId, userId, ROLE_USER, content, productId,
                null, 0, 0, 0L, requestId, null);
    }

    /** 新建助手消息（带 usage 与来源） */
    public static ChatMessage assistantMessage(Long conversationId, Long userId, String content, Long productId,
                                               String sources, int promptTokens, int completionTokens,
                                               long processingTimeMs, String requestId) {
        return new ChatMessage(null, conversationId, userId, ROLE_ASSISTANT, content, productId,
                sources, promptTokens, completionTokens, processingTimeMs, requestId, null);
    }
}
