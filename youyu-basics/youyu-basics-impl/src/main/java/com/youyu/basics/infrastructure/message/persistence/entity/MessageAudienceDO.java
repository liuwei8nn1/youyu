package com.youyu.basics.infrastructure.message.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 消息指定人员名单持久化对象（audience_type=4）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_message_audience")
public class MessageAudienceDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 消息ID */
    private Long messageId;

    /** 接收人身份ID（yy_user_identity.id） */
    private Long identityId;

    /** 接收人类型：1-顾客 2-员工 */
    private Integer userType;

    public static final String MESSAGE_ID = "message_id";
    public static final String IDENTITY_ID = "identity_id";
    public static final String USER_TYPE = "user_type";
}
