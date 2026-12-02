package com.youyu.basics.domain.message.model;

/**
 * 用户未读消息计数（按消息类型拆分，供顶栏铃铛展示）。
 */
public record MessageUnreadCount(
        int total,
        int notice,
        int message
) {
}
