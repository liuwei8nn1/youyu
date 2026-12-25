package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.ChatTurn;

/**
 * AI 会话轮次仓储端口。
 */
public interface AiTurnRepository {

    /**
     * 开流前插入 RUNNING 轮次，返回自增主键作为 turn_id。
     */
    Long insertRunning(Long conversationId, Long userId, String traceId);

    /**
     * 收尾：更新检索快照与最终状态（按主键 turn_id 更新）。
     */
    void updateResult(ChatTurn turn);

    /** 按会话 ID 物理删除全部轮次（删会话时级联） */
    void deleteByConversation(Long conversationId);
}