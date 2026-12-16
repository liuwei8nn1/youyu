package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.ChatMessageDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * AI 消息 Mapper：追加 + 整段删除，无更新入口。
 */
@Mapper
public interface ChatMessageMapper extends BaseDao<ChatMessageDO> {

    /** 完整消息流，按 id 升序 */
    default List<ChatMessageDO> listByConversation(Long conversationId) {
        return selectList(new SmartQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .orderByAsc(ChatMessageDO.ID));
    }

    /**
     * 最近 limit 条，**按 id 升序返回**（最早 → 最新）。
     * <p>
     * SQL 只能「倒序取前 N 条」才能拿到最近的，取回后再翻转：调用方要拼上下文，
     * 顺序错了模型会先看到最新一轮再看更早的，多轮对话直接歪。
     */
    default List<ChatMessageDO> listRecent(Long conversationId, int limit) {
        return selectList(new SmartQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .orderByDesc(ChatMessageDO.ID)
                .last("LIMIT " + limit)).reversed();
    }

    /** 会话涉及的调用 request_id（去重、跳过空值） */
    default List<String> listRequestIds(Long conversationId) {
        return selectList(new SmartQueryWrapper<ChatMessageDO>()
                .select(ChatMessageDO.REQUEST_ID)
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .isNotNull(ChatMessageDO.REQUEST_ID)
                .ne(ChatMessageDO.REQUEST_ID, ""))
                .stream()
                .map(ChatMessageDO::getRequestId)
                .distinct()
                .toList();
    }
}