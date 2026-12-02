package com.youyu.basics.domain.message.repository;

import com.youyu.basics.domain.message.model.MessageAudience;

import java.util.List;

/**
 * 消息指定人员名单仓储（audience_type=4）。
 */
public interface MessageAudienceRepository {

    /** 批量保存名单（先清后插由应用层控制） */
    void saveBatch(Long messageId, List<MessageAudience> audiences);

    /** 按消息查询名单 */
    List<MessageAudience> findByMessageId(Long messageId);

    /** 按消息删除名单 */
    void deleteByMessageId(Long messageId);
}
