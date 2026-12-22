package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.infrastructure.persistence.entity.ChatMessageDO;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.LinkedHashSet;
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

    /** 最近 N 条用户消息正文（id 倒序，最新在前）：意图继承与检索 query 拼接只看用户提问 */
    default List<String> listRecentUserContents(Long conversationId, int limit) {
        List<ChatMessageDO> rows = selectList(new SmartQueryWrapper<ChatMessageDO>()
                .select(ChatMessageDO.CONTENT)
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .eq(ChatMessageDO.ROLE, ChatMessage.ROLE_USER)
                .orderByDesc(ChatMessageDO.ID)
                .limit(limit));
        return CollectionUtil.filterAndMap(rows,
                row -> StringUtil.notBlank(row.getContent()),
                ChatMessageDO::getContent);
    }

    /** 会话涉及的调用 request_id（去重、跳过空值） */
    default List<String> listRequestIds(Long conversationId) {
        List<ChatMessageDO> rows = selectList(new SmartQueryWrapper<ChatMessageDO>()
                .select(ChatMessageDO.REQUEST_ID)
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId)
                .isNotNull(ChatMessageDO.REQUEST_ID)
                .apply("request_id <> ''"));
        List<String> requestIds = CollectionUtil.filterAndMap(rows,
                row -> StringUtil.notBlank(row.getRequestId()),
                ChatMessageDO::getRequestId);
        return List.copyOf(new LinkedHashSet<>(requestIds));
    }
}