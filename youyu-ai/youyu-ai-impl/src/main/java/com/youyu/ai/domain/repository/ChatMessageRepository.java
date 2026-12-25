package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.ChatMessage;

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

    /**
     * 最近 N 轮对话（按时间从旧到新）；每轮包含 user 提问与其后的 assistant 回答（assistant 可空）。
     * 调用方须在落库本轮用户消息之前取，避免把本轮问题当成上一轮历史。
     */
    List<ChatHistoryTurn> listRecentTurns(Long conversationId, int limitTurns);

    /** 按会话 ID 物理删除全部消息（删会话时级联） */
    void deleteByConversation(Long conversationId);
}