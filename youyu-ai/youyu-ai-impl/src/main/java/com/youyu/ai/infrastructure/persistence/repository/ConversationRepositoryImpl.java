package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.infrastructure.persistence.converter.ConversationConverter;
import com.youyu.ai.infrastructure.persistence.entity.ConversationDO;
import com.youyu.ai.infrastructure.persistence.mapper.ConversationMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 会话仓储实现：所有更新都带 user_id 条件，杜绝跨用户改写。
 */
@Repository
public class ConversationRepositoryImpl
        extends BaseRepositoryImpl<ConversationDO, ConversationMapper, Long>
        implements ConversationRepository {

    @Resource
    private ConversationMapper conversationMapper;

    @Override
    public Long save(Conversation conversation) {
        // 会话只在新建时走这里；轮数、摘要、删除都有各自的条件更新方法（必须带 user_id 归属约束）
        ConversationDO entity = ConversationConverter.toDO(conversation);
        super.save(entity);
        return entity.getId();
    }

    @Override
    public Optional<Conversation> findByIdAndUser(Long id, Long userId) {
        if (id == null) {
            return Optional.empty();
        }
        ConversationDO entity = conversationMapper.selectOne(new SmartQueryWrapper<ConversationDO>()
                .eq(ConversationDO.ID, id)
                .eq(ConversationDO.USER_ID, userId)
                .eq(ConversationDO.STATUS, Conversation.STATUS_ACTIVE));
        return Optional.ofNullable(ConversationConverter.toDomain(entity));
    }

    @Override
    public List<Conversation> listByUser(Long userId, int limit) {
        return conversationMapper.listByUser(userId, limit).stream()
                .map(ConversationConverter::toDomain)
                .toList();
    }

    @Override
    public void softDelete(Long id, Long userId) {
        conversationMapper.update(null, new UpdateWrapper<ConversationDO>()
                .set(ConversationDO.STATUS, Conversation.STATUS_DELETED)
                .set(ConversationDO.UPDATE_TIME, LocalDateTime.now())
                .eq(ConversationDO.ID, id)
                .eq(ConversationDO.USER_ID, userId)
                .eq(ConversationDO.STATUS, Conversation.STATUS_ACTIVE));
    }

    @Override
    public void touchAfterMessage(Long id, Long userId) {
        conversationMapper.update(null, new UpdateWrapper<ConversationDO>()
                .setSql("turn_count = turn_count + 1")
                .set(ConversationDO.LAST_MESSAGE_AT, LocalDateTime.now())
                .eq(ConversationDO.ID, id)
                .eq(ConversationDO.USER_ID, userId)
                .eq(ConversationDO.STATUS, Conversation.STATUS_ACTIVE));
    }

    @Override
    public void updateSummary(Long id, Long userId, String summary) {
        conversationMapper.update(null, new UpdateWrapper<ConversationDO>()
                .set(ConversationDO.SUMMARY, summary)
                .set(ConversationDO.UPDATE_TIME, LocalDateTime.now())
                .eq(ConversationDO.ID, id)
                .eq(ConversationDO.USER_ID, userId)
                .eq(ConversationDO.STATUS, Conversation.STATUS_ACTIVE));
    }
}