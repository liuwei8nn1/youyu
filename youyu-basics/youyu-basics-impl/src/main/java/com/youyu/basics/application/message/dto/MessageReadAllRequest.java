package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户端「全部已读」入参。
 */
@Data
@Schema(description = "用户端「全部已读」入参")
public class MessageReadAllRequest {

    /** 消息类型：1-公告 2-站内信（可空，空为全部已读） */
    @Schema(description = "消息类型：1-公告 2-站内信（可空，空为全部已读）", allowableValues = {"1", "2"})
    private Integer messageKind;
}
