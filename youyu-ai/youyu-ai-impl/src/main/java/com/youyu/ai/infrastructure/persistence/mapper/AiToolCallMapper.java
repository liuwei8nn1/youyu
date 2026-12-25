package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiToolCallDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

/**
 * AI 工具调用明细 Mapper。
 */
@Mapper
public interface AiToolCallMapper extends BaseDao<AiToolCallDO> {

    /** 按轮次批量取工具调用（按 turn_id、call_index 升序） */
    default List<AiToolCallDO> listByTurnIds(Collection<Long> turnIds) {
        if (turnIds == null || turnIds.isEmpty()) {
            return List.of();
        }
        return selectList(new SmartQueryWrapper<AiToolCallDO>()
                .in(AiToolCallDO.TURN_ID, turnIds)
                .orderByAsc(AiToolCallDO.TURN_ID)
                .orderByAsc(AiToolCallDO.CALL_INDEX));
    }

    /** 按轮次取全部工具调用（按 call_index 升序） */
    default List<AiToolCallDO> listByTurnId(Long turnId) {
        return selectList(new SmartQueryWrapper<AiToolCallDO>()
                .eq(AiToolCallDO.TURN_ID, turnId)
                .orderByAsc(AiToolCallDO.CALL_INDEX));
    }

    /** 按会话取全部工具调用（按 turn_id、call_index 升序） */
    default List<AiToolCallDO> listByConversationId(Long conversationId) {
        return selectList(new SmartQueryWrapper<AiToolCallDO>()
                .eq(AiToolCallDO.CONVERSATION_ID, conversationId)
                .orderByAsc(AiToolCallDO.TURN_ID)
                .orderByAsc(AiToolCallDO.CALL_INDEX));
    }
}