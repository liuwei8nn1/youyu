package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.ChatMessage;

import java.util.List;

/**
 * 会话消息仓储（领域端口）。
 */
public interface ChatMessageRepository {

    /** 保存一条消息 */
    void save(ChatMessage message);

    /** 按会话 ID 取完整消息流（按 id 升序）；调用方须先校验会话归属 */
    List<ChatMessage> listByConversation(Long conversationId);

    /** 取最近 N 条（按 id 升序），供上下文构造；调用方须先校验会话归属 */
    List<ChatMessage> listRecent(Long conversationId, int limit);

    /** 按会话 ID 物理删除全部消息（删会话时级联） */
    void deleteByConversation(Long conversationId);

    /** 某会话涉及的全部调用 request_id（去重、跳过空值），删会话时用它清账本正文 */
    List<String> listRequestIds(Long conversationId);
}
