package com.youyu.basics.infrastructure.message.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 消息持久化对象（公告 + 站内信共用）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "yy_message", autoResultMap = true)
public class MessageDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 消息类型：1-公告 2-站内信 */
    private Integer messageKind;

    /** 业务分类：1-业务通知 2-系统通知 3-安全提醒 4-活动营销 9-其他 */
    private Integer category;

    /** 来源：1-运营发送 2-系统产生 */
    private Integer sourceType;

    /** 标题 */
    private String title;

    /** 正文（纯文本） */
    private String content;

    /** 目标用户类型：1-顾客 2-员工 */
    private Integer targetUserType;

    /** 发送方商户ID（0=平台） */
    private Long senderMerchantId;

    /** 发送人身份ID */
    private Long senderId;

    /** 发送人名称快照 */
    private String senderName;

    /** 受众类型：1-全体 2-角色 3-商户 4-人员 5-关注者 */
    private Integer audienceType;

    /** 受众取值（JSONB 数组，Java 侧用字符串承载） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String audienceValue;

    /** 打开动作：1-仅查看 2-跳转 3-需确认 */
    private Integer actionType;

    /** 跳转地址（可空；置空时必须真正写回 null，否则旧地址永远清不掉） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String linkUrl;

    /** 业务类型 code */
    private String bizType;

    /** 业务单据ID */
    private String bizId;

    /** 幂等键 */
    private String idempotentKey;

    /** 状态：0-草稿 1-已发布 2-已撤回 */
    private Integer status;

    /** 是否置顶：1-置顶 0-不置顶 */
    private Integer pinned;

    /** 发布时间 */
    private LocalDateTime publishTime;

    /** 失效时间（可空；置空时必须真正写回 null，否则“永久有效”改不回来） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime expireTime;

    /** 撤回时间 */
    private LocalDateTime revokeTime;

    public static final String MESSAGE_KIND = "message_kind";
    public static final String CATEGORY = "category";
    public static final String SOURCE_TYPE = "source_type";
    public static final String TITLE = "title";
    public static final String TARGET_USER_TYPE = "target_user_type";
    public static final String SENDER_MERCHANT_ID = "sender_merchant_id";
    public static final String SENDER_ID = "sender_id";
    public static final String AUDIENCE_TYPE = "audience_type";
    public static final String AUDIENCE_VALUE = "audience_value";
    public static final String ACTION_TYPE = "action_type";
    public static final String BIZ_TYPE = "biz_type";
    public static final String BIZ_ID = "biz_id";
    public static final String IDEMPOTENT_KEY = "idempotent_key";
    public static final String STATUS = "status";
    public static final String PINNED = "pinned";
    public static final String PUBLISH_TIME = "publish_time";
    public static final String EXPIRE_TIME = "expire_time";
    public static final String REVOKE_TIME = "revoke_time";
}
