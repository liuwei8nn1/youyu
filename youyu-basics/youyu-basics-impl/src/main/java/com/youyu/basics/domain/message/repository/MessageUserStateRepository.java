package com.youyu.basics.domain.message.repository;

import java.util.Collection;
import java.util.Set;

/**
 * 消息用户已读状态仓储（读时懒写）。
 */
public interface MessageUserStateRepository {

    /** 标记单条已读（幂等，ON CONFLICT DO NOTHING 语义） */
    void markRead(Long messageId, Long identityId, Integer userType);

    /** 查询指定消息集合中已读的消息ID */
    Set<Long> findReadMessageIds(Long identityId, Collection<Long> messageIds);
}
