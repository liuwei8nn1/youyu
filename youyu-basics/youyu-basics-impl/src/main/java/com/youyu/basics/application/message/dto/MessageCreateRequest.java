package com.youyu.basics.application.message.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 创建消息入参（公告 / 站内信共用）。
 * <p>
 * 发送方（sender_merchant_id / sender_id / sender_name）与来源（source_type）由服务端补齐，
 * 前端不传；audience_value 前端传数组，服务端转 JSON 字符串落库。
 */
@Data
@Schema(description = "创建消息入参（公告 / 站内信共用）")
public class MessageCreateRequest {

    /** 消息类型：1-公告 2-站内信 */
    @Schema(description = "消息类型：1-公告 2-站内信", allowableValues = {"1", "2"})
    private Integer messageKind;

    /** 业务分类：1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他 */
    @Schema(description = "业务分类：1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他", allowableValues = {"1", "2", "3", "4", "9"})
    private Integer category;

    /** 标题 */
    @Schema(description = "标题")
    private String title;

    /** 正文（纯文本） */
    @Schema(description = "正文（纯文本）")
    private String content;

    /** 目标用户类型：1-顾客 2-员工 */
    @Schema(description = "目标用户类型：1-顾客 2-员工", allowableValues = {"0", "1", "2"})
    private Integer targetUserType;

    /** 受众类型：1-全体 2-指定角色 3-指定商户（本期管理端支持 1/2/3） */
    @Schema(description = "受众类型：1-全体 2-指定角色 3-指定商户（本期管理端支持 1/2/3）", allowableValues = {"1", "2", "3", "4", "5"})
    private Integer audienceType;

    /** 受众取值：角色 <b>ID</b> 列表 / 商户 ID 列表（audience_type=1 可不传；角色用 ID，编码只在商户内唯一） */
    @Schema(description = "受众取值（角色ID / 商户ID 列表）")
    private List<String> audienceValue;

    /** 打开动作：1-仅查看 2-跳转 */
    @Schema(description = "打开动作：1-仅查看 2-跳转", allowableValues = {"1", "2", "3"})
    private Integer actionType;

    /** 跳转地址（action_type=2 时） */
    @Schema(description = "跳转地址")
    private String linkUrl;

    /** 业务类型 code（如 ORDER / COUPON，可空） */
    @Schema(description = "业务类型 code")
    private String bizType;

    /** 业务单据ID（可空） */
    @Schema(description = "业务单据ID")
    private String bizId;

    /** 幂等键（可空，重复键不重复建） */
    @Schema(description = "幂等键（可空，重复键不重复建）")
    private String idempotentKey;

    /** 是否置顶：1-置顶 0-不置顶（默认 0） */
    @Schema(description = "是否置顶（1-置顶 0-不置顶）")
    private Integer pinned;

    /** 失效时间（可空，空为永久） */
    @Schema(description = "失效时间（空为永久）")
    private LocalDateTime expireTime;
}
