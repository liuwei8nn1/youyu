package com.youyu.basics.application.message.dto;

import lombok.Data;

/**
 * 用户端「我的消息」分页查询入参。
 */
@Data
public class MyMessagePageRequest {

    /** 消息类型：1-公告 2-站内信（可空，空为全部） */
    private Integer messageKind;

    /** 业务分类（可空） */
    private Integer category;
}
