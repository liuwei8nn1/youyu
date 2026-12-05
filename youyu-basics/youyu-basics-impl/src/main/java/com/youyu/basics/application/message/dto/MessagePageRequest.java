package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端消息分页查询入参。
 */
@Data
@Schema(description = "管理端消息分页查询入参")
public class MessagePageRequest {

    /** 消息类型：1-公告 2-站内信（可空） */
    @Schema(description = "消息类型：1-公告 2-站内信（可空）", allowableValues = {"1", "2"})
    private Integer messageKind;

    /** 业务分类（可空） */
    @Schema(description = "业务分类（可空）（1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他）", allowableValues = {"1", "2", "3", "4", "9"})
    private Integer category;

    /** 状态：0-草稿 1-已发布 2-已撤回（可空） */
    @Schema(description = "状态（0-草稿 1-已发布 2-已撤回）", allowableValues = {"0", "1", "2"})
    private Integer status;

    /** 目标用户类型：1-顾客 2-员工（可空） */
    @Schema(description = "目标用户类型：1-顾客 2-员工（可空）", allowableValues = {"0", "1", "2"})
    private Integer targetUserType;

    /** 标题关键字（模糊，可空） */
    @Schema(description = "标题关键字（模糊）")
    private String title;

    /** 发布时间起始（可空） */
    @Schema(description = "发布时间起始")
    private LocalDateTime startTime;

    /** 发布时间结束（可空） */
    @Schema(description = "发布时间结束")
    private LocalDateTime endTime;
}
