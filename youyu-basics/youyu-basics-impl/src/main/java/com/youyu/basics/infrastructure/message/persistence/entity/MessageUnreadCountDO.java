package com.youyu.basics.infrastructure.message.persistence.entity;

import lombok.Data;

/**
 * 未读数聚合结果（仅承载 {@code SUM(CASE WHEN ...)} 的查询结果，不映射表）。
 */
@Data
public class MessageUnreadCountDO {

    /** 未读公告数 */
    private Long noticeCount;

    /** 未读站内信数 */
    private Long messageCount;
}
