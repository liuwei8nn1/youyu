package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * AI 会话领域模型。
 * <p>
 * 会话只归属创建它的登录用户：{@code userId} 一律来自登录态，不接受客户端入参。
 * 会话本身不绑死商品，商品上下文由每条消息的可选 {@code productId} 决定。
 */
@Getter
public class Conversation {

    /** 正常状态 */
    public static final int STATUS_ACTIVE = 1;
    /** 已删除状态 */
    public static final int STATUS_DELETED = 0;

    private final Long id;
    private final Long userId;
    private final String title;
    private final int status;
    private final int turnCount;
    private final String summary;
    private final LocalDateTime lastMessageAt;
    private final LocalDateTime createTime;
    private final LocalDateTime updateTime;

    public Conversation(Long id, Long userId, String title, int status, int turnCount, String summary,
                        LocalDateTime lastMessageAt, LocalDateTime createTime, LocalDateTime updateTime) {
        this.id = id;
        this.userId = userId;
        this.title = title;
        this.status = status;
        this.turnCount = turnCount;
        this.summary = summary;
        this.lastMessageAt = lastMessageAt;
        this.createTime = createTime;
        this.updateTime = updateTime;
    }

    /** 新建会话：未落库，id 为 null，状态正常，轮数 0 */
    public static Conversation create(Long userId, String title) {
        return new Conversation(null, userId, title, STATUS_ACTIVE, 0, null, null, null, null);
    }

    /** 是否还能继续对话：已保存的完整/部分助手回答数达到上限即不可继续 */
    public boolean reachedTurnLimit(int limit) {
        return turnCount >= limit;
    }
}
