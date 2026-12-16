package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.infrastructure.persistence.converter.ChatMessageConverter;
import com.youyu.ai.infrastructure.persistence.entity.ChatMessageDO;
import com.youyu.ai.infrastructure.persistence.mapper.ChatMessageMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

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
    public void save(ChatMessage message) {
        super.save(ChatMessageConverter.toDO(message));
    }

    @Override
    public List<ChatMessage> listByConversation(Long conversationId) {
        return ChatMessageConverter.toDomain(chatMessageMapper.listByConversation(conversationId));
    }

    @Override
    public List<ChatMessage> listRecent(Long conversationId, int limit) {
        // mapper 保证「最近 limit 条、按 id 升序」，这里不再调整顺序（反转两次会变回倒序）
        return ChatMessageConverter.toDomain(chatMessageMapper.listRecent(conversationId, limit));
    }

    @Override
    public void deleteByConversation(Long conversationId) {
        chatMessageMapper.delete(new SmartQueryWrapper<ChatMessageDO>()
                .eq(ChatMessageDO.CONVERSATION_ID, conversationId));
    }

    @Override
    public List<String> listRequestIds(Long conversationId) {
        return chatMessageMapper.listRequestIds(conversationId);
    }
}