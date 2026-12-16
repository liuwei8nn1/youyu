package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.infrastructure.persistence.entity.ConversationDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * AI 会话 Mapper：通用能力由 {@link BaseDao} 提供，归属查询用 SmartQueryWrapper。
 */
@Mapper
public interface ConversationMapper extends BaseDao<ConversationDO> {

    /** 按用户取正常会话，按更新时间倒序；limit 由调用方给固定常量，不接受外部拼接 */
    default List<ConversationDO> listByUser(Long userId, int limit) {
        return selectList(new SmartQueryWrapper<ConversationDO>()
                .eq(ConversationDO.USER_ID, userId)
                .eq(ConversationDO.STATUS, Conversation.STATUS_ACTIVE)
                .orderByDesc(ConversationDO.UPDATE_TIME)
                .last("LIMIT " + limit));
    }
}