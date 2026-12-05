package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 用户端「我的消息」分页查询入参。
 */
@Data
@Schema(description = "用户端「我的消息」分页查询入参")
public class MyMessagePageRequest {

    /** 消息类型：1-公告 2-站内信（可空，空为全部） */
    @Schema(description = "消息类型：1-公告 2-站内信（可空，空为全部）", allowableValues = {"1", "2"})
    private Integer messageKind;

    /** 业务分类（可空） */
    @Schema(description = "业务分类（可空）（1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他）", allowableValues = {"1", "2", "3", "4", "9"})
    private Integer category;
}
