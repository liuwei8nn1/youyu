package com.youyu.basics.application.message.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理端消息分页查询入参。
 */
@Data
public class MessagePageRequest {

    /** 消息类型：1-公告 2-站内信（可空） */
    private Integer messageKind;

    /** 业务分类（可空） */
    private Integer category;

    /** 状态：0-草稿 1-已发布 2-已撤回（可空） */
    private Integer status;

    /** 目标用户类型：1-顾客 2-员工（可空） */
    private Integer targetUserType;

    /** 标题关键字（模糊，可空） */
    private String title;

    /** 发布时间起始（可空） */
    private LocalDateTime startTime;

    /** 发布时间结束（可空） */
    private LocalDateTime endTime;
}
