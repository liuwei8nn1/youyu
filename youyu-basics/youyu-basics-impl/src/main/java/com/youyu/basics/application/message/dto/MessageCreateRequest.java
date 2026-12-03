package com.youyu.basics.application.message.dto;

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
public class MessageCreateRequest {

    /** 消息类型：1-公告 2-站内信 */
    private Integer messageKind;

    /** 业务分类：1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他 */
    private Integer category;

    /** 标题 */
    private String title;

    /** 正文（纯文本） */
    private String content;

    /** 目标用户类型：1-顾客 2-员工 */
    private Integer targetUserType;

    /** 受众类型：1-全体 2-指定角色 3-指定商户（本期管理端支持 1/2/3） */
    private Integer audienceType;

    /** 受众取值：角色 <b>ID</b> 列表 / 商户 ID 列表（audience_type=1 可不传；角色用 ID，编码只在商户内唯一） */
    private List<String> audienceValue;

    /** 打开动作：1-仅查看 2-跳转 */
    private Integer actionType;

    /** 跳转地址（action_type=2 时） */
    private String linkUrl;

    /** 业务类型 code（如 ORDER / COUPON，可空） */
    private String bizType;

    /** 业务单据ID（可空） */
    private String bizId;

    /** 幂等键（可空，重复键不重复建） */
    private String idempotentKey;

    /** 是否置顶：1-置顶 0-不置顶（默认 0） */
    private Integer pinned;

    /** 失效时间（可空，空为永久） */
    private LocalDateTime expireTime;
}
