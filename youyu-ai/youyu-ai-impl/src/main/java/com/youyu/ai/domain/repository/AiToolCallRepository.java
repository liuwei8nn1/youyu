package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiToolCall;

import java.util.Collection;
import java.util.List;

/**
 * AI 工具调用明细仓储端口。
 */
public interface AiToolCallRepository {

    /** 批量保存一轮内的工具调用（按 callIndex 升序写入） */
    void saveBatch(List<AiToolCall> calls);

    /** 按轮次批量取工具调用，供历史消息详情组装 */
    List<AiToolCall> listByTurnIds(Collection<Long> turnIds);

    /** 按轮次取全部工具调用（按 callIndex 升序） */
    List<AiToolCall> listByTurnId(Long turnId);

    /** 按会话取全部工具调用（按 turn_id、call_index 升序） */
    List<AiToolCall> listByConversationId(Long conversationId);

    /** 按会话 ID 物理删除全部工具调用（删会话时级联） */
    void deleteByConversation(Long conversationId);
}