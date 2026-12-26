package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.infrastructure.persistence.converter.ChatMessageConverter;
import com.youyu.ai.infrastructure.persistence.entity.ChatMessageDO;
import com.youyu.ai.infrastructure.persistence.mapper.ChatMessageMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 消息仓储实现：只追加、按会话整段删除。
 */
@Repository
public class ChatMessageRepositoryImpl
        extends BaseRepositoryImpl<ChatMessageDO, ChatMessageMapper, Long>
        implements ChatMessageRepository {

    @Resource
    private ChatMessageMapper chatMessageMapper;

    @Override
    public Long save(ChatMessage message) {
        ChatMessageDO entity = ChatMessageConverter.toDO(message);
        super.save(entity);
        return entity.getId();
    }

    @Override
    public List<ChatMessage> listByConversation(Long conversationId) {
        return ChatMessageConverter.toDomain(chatMessageMapper.listByConversation(conversationId));
    }

    @Override
    public Optional<ChatMessage> findById(Long id) {
        ChatMessageDO entity = chatMessageMapper.selectById(id);
        return entity == null ? Optional.empty() : Optional.of(ChatMessageConverter.toDomain(entity));
    }

    @Override
    public Optional<ChatMessage> findUserMessageByTurnId(Long turnId) {
        List<ChatMessageDO> rows = chatMessageMapper.selectList(new SmartQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO.TURN_ID, turnId)
                .eq(ChatMessageDO.ROLE, ChatMessage.ROLE_USER)
                .orderByAsc(ChatMessageDO.ID)
                .limit(1));
        if (rows == null || rows.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(ChatMessageConverter.toDomain(rows.get(0)));
    }

    @Override
    public List<ChatHistoryTurn> listRecentTurns(Long conversationId, int limitTurns, Long excludeTurnId) {
        if (limitTurns <= 0) {
            return List.of();
        }
        List<ChatMessageDO> rows = chatMessageMapper.listRecentMessages(conversationId, limitTurns * 2, excludeTurnId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<ChatMessageDO> ordered = new ArrayList<>(rows);
        Collections.reverse(ordered);

        List<ChatHistoryTurn> turns = new ArrayList<>();
        String pendingUser = null;
        for (ChatMessageDO row : ordered) {
            if (ChatMessage.ROLE_USER.equals(row.getRole())) {
                if (pendingUser != null) {
                    turns.add(new ChatHistoryTurn(pendingUser, null));
                }
                pendingUser = row.getContent();
            } else if (ChatMessage.ROLE_ASSISTANT.equals(row.getRole()) && pendingUser != null) {
                turns.add(new ChatHistoryTurn(pendingUser, row.getContent()));
                pendingUser = null;
            }
        }
        if (pendingUser != null) {
            turns.add(new ChatHistoryTurn(pendingUser, null));
        }
        if (turns.size() > limitTurns) {
            return new ArrayList<>(turns.subList(turns.size() - limitTurns, turns.size()));
        }
        return turns;
    }

    @Override
    public void deleteByConversation(Long conversationId) {
        chatMessageMapper.delete(new SmartQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId));
    }
}