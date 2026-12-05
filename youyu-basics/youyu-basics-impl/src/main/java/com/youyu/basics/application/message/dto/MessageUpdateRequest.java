package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "更新消息入参")
public class MessageUpdateRequest {

    /** 消息ID */
    @Schema(description = "消息ID")
    private Long id;

    /** 业务分类 */
    @Schema(description = "业务分类（1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他）", allowableValues = {"1", "2", "3", "4", "9"})
    private Integer category;

    /** 标题 */
    @Schema(description = "标题")
    private String title;

    /** 正文（纯文本） */
    @Schema(description = "正文（纯文本）")
    private String content;

    /** 受众类型（仅草稿生效） */
    @Schema(description = "受众类型（仅草稿生效）（1-全体 2-指定角色 3-指定商户 4-指定个人 5-关注者）", allowableValues = {"1", "2", "3", "4", "5"})
    private Integer audienceType;

    /** 受众取值（仅草稿生效） */
    @Schema(description = "受众取值（仅草稿生效）")
    private List<String> audienceValue;

    /** 打开动作 */
    @Schema(description = "打开动作（1-仅查看 2-跳转 3-需确认）", allowableValues = {"1", "2", "3"})
    private Integer actionType;

    /** 跳转地址 */
    @Schema(description = "跳转地址")
    private String linkUrl;

    /** 是否置顶 */
    @Schema(description = "是否置顶（1-置顶 0-不置顶）")
    private Integer pinned;

    /** 失效时间 */
    @Schema(description = "失效时间")
    private LocalDateTime expireTime;
}
