package com.youyu.basics.domain.message.model;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.message.command.MessageCreateCmd;
import com.youyu.basics.domain.message.command.MessageEditAudienceCmd;
import com.youyu.basics.domain.message.command.MessageEditContentCmd;
import com.youyu.basics.domain.message.enums.MessageStatus;
import com.youyu.basics.domain.message.enums.SourceType;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.StringUtil;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 消息聚合根（公告与站内信共用一张表，靠 {@code messageKind} 区分）。
 * <p>
 * 生命周期不变量集中在领域层：{@link #publish} / {@link #withdraw} 校验状态流转，
 * {@link #editContent} 与 {@link #editAudience} 区分「内容可改、受众草稿才可改」，
 * 应用层不得绕过这些方法直接 set 状态。
 */
@Getter
@Setter
public class Message {

    /** 主键 */
    private Long id;

    /** 消息类型：1-公告 2-站内信（{@link com.youyu.basics.domain.message.enums.MessageKind}） */
    private Integer messageKind;

    /** 业务分类（{@link com.youyu.basics.domain.message.enums.MessageCategory}） */
    private Integer category;

    /** 来源：1-运营发送 2-系统产生 */
    private Integer sourceType;

    /** 标题 */
    private String title;

    /** 正文（纯文本，前端 pre-wrap 展示） */
    private String content;

    /** 目标用户类型：1-顾客 2-员工（对齐 common 的 UserType） */
    private Integer targetUserType;

    /** 发送方商户ID（0=平台，正整数=商户） */
    private Long senderMerchantId;

    /** 发送人身份ID（yy_user_identity.id） */
    private Long senderId;

    /** 发送人名称快照 */
    private String senderName;

    /** 受众类型（{@link com.youyu.basics.domain.message.enums.AudienceType}） */
    private Integer audienceType;

    /** 受众取值（角色 <b>ID</b> / 商户 ID 列表；audience_type=1/4/5 时为空；落库时转 JSON） */
    private List<String> audienceValue;

    /** 打开动作：1-仅查看 2-跳转 3-需确认 */
    private Integer actionType;

    /** 跳转地址（action_type=2 时使用） */
    private String linkUrl;

    /** 业务类型 code（发送方定义，如 ORDER / COUPON，仅用于列表筛选与关联） */
    private String bizType;

    /** 业务单据ID（biz_type 对应的业务主键） */
    private String bizId;

    /** 幂等键（发送方提供，重复发送同键不重复建消息） */
    private String idempotentKey;

    /** 状态：0-草稿 1-已发布 2-已撤回（{@link MessageStatus}） */
    private Integer status;

    /** 是否置顶：1-置顶 0-不置顶 */
    private Integer pinned;

    /** 发布时间 */
    private LocalDateTime publishTime;

    /** 失效时间（过期后受众不可见；空为永久） */
    private LocalDateTime expireTime;

    /** 撤回时间 */
    private LocalDateTime revokeTime;

    /** 当前用户是否已读（仅查询装配，不落库、不参与领域行为） */
    private Boolean read;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 创建人身份ID */
    private Long createBy;

    /** 更新人身份ID */
    private Long updateBy;

    /**
     * 创建草稿。
     */
    public static Message draft(MessageCreateCmd cmd) {
        String title = StringUtil.trim(cmd.title());
        String content = StringUtil.trim(cmd.content());
        if (StringUtil.isBlank(title)) {
            throw BusinessFaultException.of(BasicsI18nKey.MESSAGE_TITLE_REQUIRED);
        }
        if (StringUtil.isBlank(content)) {
            throw BusinessFaultException.of(BasicsI18nKey.MESSAGE_CONTENT_REQUIRED);
        }
        Message message = new Message();
        message.setMessageKind(cmd.messageKind());
        message.setCategory(cmd.category());
        // 领域工厂只承载「运营创建草稿」语义，系统产生消息走未来的独立入口
        message.setSourceType(SourceType.MANUAL.getValue());
        message.setTitle(title);
        message.setContent(content);
        message.setTargetUserType(cmd.targetUserType());
        message.setActionType(cmd.actionType());
        message.setLinkUrl(cmd.linkUrl());
        message.setBizType(cmd.bizType());
        message.setBizId(cmd.bizId());
        // 空串归一为 null：MySQL 唯一键允许多个 NULL，但会把 "" 当成同一个值，第二次空串插入就会冲突
        message.setIdempotentKey(StringUtil.isBlank(cmd.idempotentKey()) ? null : StringUtil.trim(cmd.idempotentKey()));
        message.setPinned(normalizePinned(cmd.pinned()));
        message.setExpireTime(cmd.expireTime());
        message.setStatus(MessageStatus.DRAFT.getValue());
        message.applyAudience(cmd.audienceType(), cmd.audienceValue());
        return message;
    }

    /**
     * 发布（仅草稿可发布）。
     */
    public void publish(LocalDateTime now) {
        requireStatus(MessageStatus.DRAFT, I18N.msg(BasicsI18nKey.MESSAGE_DRAFT_ONLY_PUBLISH));
        this.status = MessageStatus.PUBLISHED.getValue();
        this.publishTime = now;
        this.revokeTime = null;
    }

    /**
     * 撤回（仅已发布可撤回）。
     */
    public void withdraw(LocalDateTime now) {
        requireStatus(MessageStatus.PUBLISHED, I18N.msg(BasicsI18nKey.MESSAGE_PUBLISHED_ONLY_WITHDRAW));
        this.status = MessageStatus.WITHDRAWN.getValue();
        this.revokeTime = now;
    }

    /**
     * 编辑内容类字段：草稿与已发布均可，撤回后不可再编辑。
     */
    public void editContent(MessageEditContentCmd cmd) {
        if (isWithdrawn()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.MESSAGE_WITHDRAWN_NOT_EDITABLE);
        }
        String title = StringUtil.trim(cmd.title());
        String content = StringUtil.trim(cmd.content());
        if (StringUtil.isBlank(title)) {
            throw BusinessFaultException.of(BasicsI18nKey.MESSAGE_TITLE_REQUIRED);
        }
        if (StringUtil.isBlank(content)) {
            throw BusinessFaultException.of(BasicsI18nKey.MESSAGE_CONTENT_REQUIRED);
        }
        this.title = title;
        this.content = content;
        this.category = cmd.category();
        this.actionType = cmd.actionType();
        this.linkUrl = cmd.linkUrl();
        this.expireTime = cmd.expireTime();
        this.pinned = normalizePinned(cmd.pinned());
    }

    /**
     * 编辑受众字段：仅草稿可改（发布后受众即生效，改动会造成已读口径混乱）。
     */
    public void editAudience(MessageEditAudienceCmd cmd) {
        if (!isDraft()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, BasicsI18nKey.MESSAGE_DRAFT_ONLY_AUDIENCE);
        }
        applyAudience(cmd.audienceType(), cmd.audienceValue());
    }

    public boolean isDraft() {
        return MessageStatus.DRAFT.getValue().equals(status);
    }

    public boolean isPublished() {
        return MessageStatus.PUBLISHED.getValue().equals(status);
    }

    public boolean isWithdrawn() {
        return MessageStatus.WITHDRAWN.getValue().equals(status);
    }

    private void applyAudience(Integer audienceType, List<String> audienceValue) {
        this.audienceType = audienceType;
        this.audienceValue = audienceValue;
    }

    private void requireStatus(MessageStatus expected, String message) {
        if (!expected.getValue().equals(this.status)) {
            throw BusinessFaultException.of(message);
        }
    }

    private static Integer normalizePinned(Integer pinned) {
        return pinned != null && pinned == 1 ? 1 : 0;
    }
}
