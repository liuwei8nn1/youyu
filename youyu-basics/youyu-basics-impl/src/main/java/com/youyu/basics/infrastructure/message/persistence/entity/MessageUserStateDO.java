package com.youyu.basics.infrastructure.message.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 消息用户状态持久化对象（读时懒写）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_message_user_state")
public class MessageUserStateDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 消息ID */
    private Long messageId;

    /** 接收人身份ID（yy_user_identity.id） */
    private Long identityId;

    /** 接收人类型：1-顾客 2-员工 */
    private Integer userType;

    /** 阅读时间（null 视为未读） */
    private LocalDateTime readTime;

    /** 用户侧软删除：1-已删除 0-未删除（预留） */
    private Integer deleted;

    /** 用户侧置顶：1-置顶 0-不置顶（预留） */
    private Integer pinned;

    public static final String MESSAGE_ID = "message_id";
    public static final String IDENTITY_ID = "identity_id";
    public static final String USER_TYPE = "user_type";
    public static final String READ_TIME = "read_time";
}
