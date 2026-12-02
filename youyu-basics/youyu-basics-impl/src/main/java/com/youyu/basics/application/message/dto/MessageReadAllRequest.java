package com.youyu.basics.application.message.dto;

import lombok.Data;

/**
 * 用户端「全部已读」入参。
 */
@Data
public class MessageReadAllRequest {

    /** 消息类型：1-公告 2-站内信（可空，空为全部已读） */
    private Integer messageKind;
}
