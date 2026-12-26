package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.ChatMessage;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * 会话消息仓储（领域端口）。
 */
public interface ChatMessageRepository {

    /** 保存一条消息，返回落库后的消息 ID */
    Long save(ChatMessage message);

    /** 按会话 ID 取完整消息流（按 id 升序）；调用方须先校验会话归属 */
    List<ChatMessage> listByConversation(Long conversationId);

    /** 按主键取单条消息（用于工具调用明细接口校验归属） */
    Optional<ChatMessage> findById(Long id);

    /** 按轮次 ID 取该轮用户消息（重试时复用原提问与商品上下文） */
    Optional<ChatMessage> findUserMessageByTurnId(Long turnId);

    /**
     * 最近 N 轮对话（按时间从旧到新）；每轮包含 user 提问与其后的 assistant 回答（assistant 可空）。
     * 调用方须在落库本轮用户消息之前取，避免把本轮问题当成上一轮历史。
     */
    default List<ChatHistoryTurn> listRecentTurns(Long conversationId, int limitTurns) {
        return listRecentTurns(conversationId, limitTurns, null);
    }

    /**
     * 最近 N 轮对话；{@code excludeTurnId} 非空时排除该轮次的消息（重试复用原轮次时排除本轮用户消息）。
     */
    List<ChatHistoryTurn> listRecentTurns(Long conversationId, int limitTurns, @Nullable Long excludeTurnId);

    /** 按会话 ID 物理删除全部消息（删会话时级联） */
    void deleteByConversation(Long conversationId);
}