package com.youyu.basics.interfaces.message.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息列表 VO。
 * <p>
 * 主键 / 发送方 / 商户 ID 用 String 返回，避免前端 JS 大整数精度丢失。
 */
@Data
@Schema(description = "消息列表 VO")
public class MessageVO {

    @Schema(description = "消息ID")
    private String id;

    /** 消息类型：1-公告 2-站内信 */
    @Schema(description = "消息类型：1-公告 2-站内信", allowableValues = {"1", "2"})
    private Integer messageKind;

    /** 业务分类 */
    @Schema(description = "业务分类（1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他）", allowableValues = {"1", "2", "3", "4", "9"})
    private Integer category;

    /** 来源：1-运营发送 2-系统产生 */
    @Schema(description = "来源：1-运营发送 2-系统产生")
    private Integer sourceType;

    @Schema(description = "标题")
    private String title;

    /** 目标用户类型：1-顾客 2-员工 */
    @Schema(description = "目标用户类型：1-顾客 2-员工", allowableValues = {"0", "1", "2"})
    private Integer targetUserType;

    /** 发送方商户ID（0=平台） */
    @Schema(description = "发送方商户ID（0=平台）")
    private String senderMerchantId;

    /** 发送人身份ID */
    @Schema(description = "发送人身份ID")
    private String senderId;

    /** 发送人名称快照 */
    @Schema(description = "发送人名称快照")
    private String senderName;

    /** 受众类型 */
    @Schema(description = "受众类型（1-全体 2-指定角色 3-指定商户 4-指定个人 5-关注者）", allowableValues = {"1", "2", "3", "4", "5"})
    private Integer audienceType;

    /** 受众取值（角色 <b>ID</b> / 商户 ID 列表） */
    @Schema(description = "受众取值（角色ID / 商户ID 列表）")
    private List<String> audienceValue;

    /** 打开动作：1-仅查看 2-跳转 3-需确认 */
    @Schema(description = "打开动作：1-仅查看 2-跳转 3-需确认", allowableValues = {"1", "2", "3"})
    private Integer actionType;

    @Schema(description = "跳转地址")
    private String linkUrl;

    /** 业务类型 code */
    @Schema(description = "业务类型 code")
    private String bizType;

    /** 业务单据ID */
    @Schema(description = "业务单据ID")
    private String bizId;

    /** 状态：0-草稿 1-已发布 2-已撤回 */
    @Schema(description = "状态（0-草稿 1-已发布 2-已撤回）", allowableValues = {"0", "1", "2"})
    private Integer status;

    /** 是否置顶：1-置顶 0-不置顶 */
    @Schema(description = "是否置顶（1-置顶 0-不置顶）")
    private Integer pinned;

    @Schema(description = "发布时间")
    private LocalDateTime publishTime;

    @Schema(description = "失效时间")
    private LocalDateTime expireTime;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /** 当前用户是否已读（用户端列表 / 详情返回；管理端为 null） */
    @Schema(description = "当前用户是否已读")
    private Boolean read;
}
