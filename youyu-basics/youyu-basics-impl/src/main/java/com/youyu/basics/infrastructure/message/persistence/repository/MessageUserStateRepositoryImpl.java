package com.youyu.basics.infrastructure.message.persistence.repository;

import com.youyu.basics.domain.message.repository.MessageUserStateRepository;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageUserStateDO;
import com.youyu.basics.infrastructure.message.persistence.mapper.MessageUserStateMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 消息用户状态仓储实现（读时懒写）。
 */
@Repository
public class MessageUserStateRepositoryImpl
        extends BaseRepositoryImpl<MessageUserStateDO, MessageUserStateMapper, Long>
        implements MessageUserStateRepository {

    @Override
    public void markRead(Long messageId, Long identityId, Integer userType) {
        baseDao.markRead(messageId, identityId, userType);
    }

    @Override
    public Set<Long> findReadMessageIds(Long identityId, Collection<Long> messageIds) {
        if (messageIds == null || messageIds.isEmpty()) {
            return Set.of();
        }
        return this.selectList(new SmartQueryWrapper<MessageUserStateDO>()
                        .eq(MessageUserStateDO.IDENTITY_ID, identityId)
                        .in(MessageUserStateDO.MESSAGE_ID, messageIds))
                .stream()
                .map(MessageUserStateDO::getMessageId)
                .collect(Collectors.toSet());
    }
}
