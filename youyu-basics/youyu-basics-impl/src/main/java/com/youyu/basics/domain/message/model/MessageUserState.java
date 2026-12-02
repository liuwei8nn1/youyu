package com.youyu.basics.domain.message.model;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 消息用户状态（读时懒写，不随发送 fan-out）。
 * <p>
 * 每个「读过的人」占一行；未读 = 可见消息条数 - 已读行数。
 */
@Data
public class MessageUserState {

    /** 主键 */
    private Long id;

    /** 消息ID */
    private Long messageId;

    /** 接收人身份ID（yy_user_identity.id） */
    private Long identityId;

    /** 接收人类型：1-顾客 2-员工 */
    private Integer userType;

    /** 阅读时间（null 视为未读） */
    private LocalDateTime readTime;

    /** 用户侧软删除标记：1-已删除 0-未删除（预留） */
    private Integer deleted;

    /** 用户侧置顶：1-置顶 0-不置顶（预留） */
    private Integer pinned;
}
