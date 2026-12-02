package com.youyu.basics.application.message.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 更新消息入参。
 * <p>
 * 内容类字段草稿/已发布均可改；受众字段（audience_type / audience_value）仅草稿生效，
 * 已发布时忽略（由应用层按当前状态决定）。
 */
@Data
public class MessageUpdateRequest {

    /** 消息ID */
    private Long id;

    /** 业务分类 */
    private Integer category;

    /** 标题 */
    private String title;

    /** 正文（纯文本） */
    private String content;

    /** 受众类型（仅草稿生效） */
    private Integer audienceType;

    /** 受众取值（仅草稿生效） */
    private List<String> audienceValue;

    /** 打开动作 */
    private Integer actionType;

    /** 跳转地址 */
    private String linkUrl;

    /** 是否置顶 */
    private Integer pinned;

    /** 失效时间 */
    private LocalDateTime expireTime;
}
