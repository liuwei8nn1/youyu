package com.youyu.basics.domain.message.model;

import lombok.Data;

/**
 * 消息指定人员名单（audience_type=4 的接收名单，属于 Message 聚合的一部分）。
 * <p>
 * 一行 = 一个接收人身份ID；发送方批量写入，不做 fan-out 到用户状态表。
 */
@Data
public class MessageAudience {

    /** 消息ID */
    private Long messageId;

    /** 接收人身份ID（yy_user_identity.id） */
    private Long identityId;

    /** 接收人类型：1-顾客 2-员工（冗余自 message.target_user_type，便于独立查询） */
    private Integer userType;
}
