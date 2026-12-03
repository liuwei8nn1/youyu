package com.youyu.basics.interfaces.message.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息列表 VO。
 * <p>
 * 主键 / 发送方 / 商户 ID 用 String 返回，避免前端 JS 大整数精度丢失。
 */
@Data
public class MessageVO {

    private String id;

    /** 消息类型：1-公告 2-站内信 */
    private Integer messageKind;

    /** 业务分类 */
    private Integer category;

    /** 来源：1-运营发送 2-系统产生 */
    private Integer sourceType;

    private String title;

    /** 目标用户类型：1-顾客 2-员工 */
    private Integer targetUserType;

    /** 发送方商户ID（0=平台） */
    private String senderMerchantId;

    /** 发送人身份ID */
    private String senderId;

    /** 发送人名称快照 */
    private String senderName;

    /** 受众类型 */
    private Integer audienceType;

    /** 受众取值（角色 <b>ID</b> / 商户 ID 列表） */
    private List<String> audienceValue;

    /** 打开动作：1-仅查看 2-跳转 3-需确认 */
    private Integer actionType;

    private String linkUrl;

    /** 业务类型 code */
    private String bizType;

    /** 业务单据ID */
    private String bizId;

    /** 状态：0-草稿 1-已发布 2-已撤回 */
    private Integer status;

    /** 是否置顶：1-置顶 0-不置顶 */
    private Integer pinned;

    private LocalDateTime publishTime;

    private LocalDateTime expireTime;

    private LocalDateTime createTime;

    /** 当前用户是否已读（用户端列表 / 详情返回；管理端为 null） */
    private Boolean read;
}
