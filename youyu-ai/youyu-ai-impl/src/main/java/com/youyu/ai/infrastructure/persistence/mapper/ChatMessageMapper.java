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

    /** 会话涉及的调用 request_id（去重、跳过空值） */
    default List<String> listRequestIds(Long conversationId) {
        return selectList(new SmartQueryWrapper<ChatMessageDO>()
                .select(ChatMessageDO.REQUEST_ID)
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .isNotNull(ChatMessageDO.REQUEST_ID)
                .apply("request_id <> ''"))
                .stream()
                .map(ChatMessageDO::getRequestId)
                .distinct()
                .toList();
    }
}