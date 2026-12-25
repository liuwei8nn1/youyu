package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.repository.AiToolCallRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiToolCallConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiToolCallDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiToolCallMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * AI 工具调用明细仓储实现：按会话整段删除，轮次内批量写入。
 */
@Repository
public class AiToolCallRepositoryImpl
        extends BaseRepositoryImpl<AiToolCallDO, AiToolCallMapper, Long>
        implements AiToolCallRepository {

    @Resource
    private AiToolCallMapper aiToolCallMapper;

    @Override
    public void saveBatch(List<AiToolCall> calls) {
        if (calls == null || calls.isEmpty()) {
            return;
        }
        // TODO 阶段 C 工具调用量上来后改为 mapper 批量 INSERT（当前每轮工具调用条数很少）
        for (AiToolCall call : calls) {
            super.save(AiToolCallConverter.toDO(call));
        }
    }

    @Override
    public List<AiToolCall> listByTurnIds(Collection<Long> turnIds) {
        return AiToolCallConverter.toDomain(aiToolCallMapper.listByTurnIds(turnIds));
    }

    @Override
    public List<AiToolCall> listByTurnId(Long turnId) {
        return AiToolCallConverter.toDomain(aiToolCallMapper.listByTurnId(turnId));
    }

    @Override
    public List<AiToolCall> listByConversationId(Long conversationId) {
        return AiToolCallConverter.toDomain(aiToolCallMapper.listByConversationId(conversationId));
    }

    @Override
    public void deleteByConversation(Long conversationId) {
        aiToolCallMapper.delete(new SmartQueryWrapper<AiToolCallDO>()
                .eq(AiToolCallDO.CONVERSATION_ID, conversationId));
    }
}