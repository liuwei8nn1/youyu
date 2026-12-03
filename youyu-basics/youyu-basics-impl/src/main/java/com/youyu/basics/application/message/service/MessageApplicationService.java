package com.youyu.basics.application.message.service;

import com.youyu.basics.application.message.converter.MessageCommandConverter;
import com.youyu.basics.application.message.converter.MessageQueryConverter;
import com.youyu.basics.application.message.dto.MessageCreateRequest;
import com.youyu.basics.application.message.dto.MessagePageRequest;
import com.youyu.basics.application.message.dto.MessageUpdateRequest;
import com.youyu.basics.application.operlog.service.OperLogRecorder;
import com.youyu.basics.domain.message.command.MessageCreateCmd;
import com.youyu.basics.domain.message.enums.ActionType;
import com.youyu.basics.domain.message.enums.AudienceType;
import com.youyu.basics.domain.message.enums.MessageCategory;
import com.youyu.basics.domain.message.enums.MessageKind;
import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.domain.message.repository.MessageRepository;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.DomainException;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 消息应用服务（管理端：公告 + 站内信的创建 / 编辑 / 发布 / 撤回 / 删除 / 分页）。
 * <p>
 * 一期仅平台运营可管理（权限码 {@code message:*} 由平台菜单 scope=1 控制），
 * 发送方固定为平台；「商户 → 本店顾客」场景后续开放入口时，只需放宽
 * {@link #requirePlatformStaff()} 并放开菜单 scope，表结构与用户端读取逻辑无需改动。
 */
@Slf4j
@Service
public class MessageApplicationService {

    public static final String MODULE_MESSAGE = "message";

    /** 单页上限：挡住 pageSize=-1（框架的“不分页”语义）和超大页 */
    private static final long MAX_PAGE_SIZE = 100;

    @Resource
    private MessageRepository messageRepository;

    @Resource
    private OperLogRecorder operLogRecorder;

    /** 管理端分页（平台看全部，含草稿 / 已撤回） */
    public Page<Message> pageQuery(Page<?> page, MessagePageRequest request) {
        requirePlatformStaff();
        capPageSize(page);
        return messageRepository.pageQuery(page, MessageQueryConverter.INSTANCE.toQuery(request));
    }

    /** 管理端详情（含正文，不做可见性过滤，供编辑回显） */
    public Message detail(Long id) {
        requirePlatformStaff();
        return requireMessage(id);
    }

    /** 创建草稿 */
    public void create(MessageCreateRequest request) {
        UserInfo userInfo = requirePlatformStaff();
        validateCreate(request);
        request.setLinkUrl(normalizeLinkUrl(request.getLinkUrl()));

        String idempotentKey = request.getIdempotentKey();
        if (StringUtil.notBlank(idempotentKey) && messageRepository.existsByIdempotentKey(idempotentKey)) {
            throw new DomainException("相同幂等键的消息已存在");
        }

        MessageCreateCmd cmd = MessageCommandConverter.INSTANCE.toCreateCmd(request);
        Message message = Message.draft(cmd);
        fillSender(message, userInfo);
        try {
            messageRepository.save(message);
        } catch (DuplicateKeyException e) {
            // 并发下发同键：前置 exists 检查可能同时通过，最终由唯一键 uk_idempotent 兜底
            log.warn("[message] 幂等键冲突: key={}", idempotentKey);
            throw new DomainException("相同幂等键的消息已存在");
        }
        operLogRecorder.record(MODULE_MESSAGE, "创建消息", request);
        log.info("[message] 创建消息: id={}, kind={}, title={}", message.getId(), message.getMessageKind(), message.getTitle());
    }

    /** 编辑（草稿可改全部；已发布只改内容类字段） */
    public void update(MessageUpdateRequest request) {
        UserInfo userInfo = requirePlatformStaff();
        if (request.getId() == null) {
            throw new DomainException("消息ID不能为空");
        }
        Message message = messageRepository.findById(request.getId());
        if (message == null) {
            throw new DomainException("消息不存在");
        }
        if (message.isWithdrawn()) {
            throw new DomainException("已撤回的消息不可编辑");
        }
        validateContent(request.getCategory(), request.getActionType(),
                request.getLinkUrl(), request.getTitle());
        validateExpire(request.getExpireTime(), message.getExpireTime());
        request.setLinkUrl(normalizeLinkUrl(request.getLinkUrl()));
        // 内容类字段：草稿 / 已发布均可
        message.editContent(MessageCommandConverter.INSTANCE.toEditContentCmd(request));
        // 受众字段：仅草稿生效，已发布忽略（不报错，保持编辑幂等）
        if (message.isDraft()) {
            validateAudience(request.getAudienceType(), request.getAudienceValue(), message.getTargetUserType());
            message.editAudience(MessageCommandConverter.INSTANCE.toEditAudienceCmd(request));
        }
        message.setUpdateBy(userInfo.getSid());
        requireAffected(messageRepository.update(message));
        operLogRecorder.record(MODULE_MESSAGE, "编辑消息", request);
    }

    /** 发布 */
    public void publish(Long id) {
        UserInfo userInfo = requirePlatformStaff();
        Message message = requireDraft(id);
        message.publish(LocalDateTime.now());
        message.setUpdateBy(userInfo.getSid());
        requireAffected(messageRepository.update(message));
        operLogRecorder.record(MODULE_MESSAGE, "发布消息", id);
    }

    /** 撤回 */
    public void withdraw(Long id) {
        UserInfo userInfo = requirePlatformStaff();
        Message message = requirePublished(id);
        message.withdraw(LocalDateTime.now());
        message.setUpdateBy(userInfo.getSid());
        requireAffected(messageRepository.update(message));
        operLogRecorder.record(MODULE_MESSAGE, "撤回消息", id);
    }

    /** 物理删除（仅草稿） */
    public void delete(Long id) {
        requirePlatformStaff();
        Message message = requireDraft(id);
        requireAffected(messageRepository.removeById(message.getId()));
        operLogRecorder.record(MODULE_MESSAGE, "删除消息", id);
    }

    private Message requireDraft(Long id) {
        Message message = requireMessage(id);
        if (!message.isDraft()) {
            throw new DomainException("只有草稿状态的消息可执行该操作");
        }
        return message;
    }

    private Message requirePublished(Long id) {
        Message message = requireMessage(id);
        if (!message.isPublished()) {
            throw new DomainException("只有已发布状态的消息可撤回");
        }
        return message;
    }

    private Message requireMessage(Long id) {
        if (id == null) {
            throw new DomainException("消息ID不能为空");
        }
        Message message = messageRepository.findById(id);
        if (message == null) {
            throw new DomainException("消息不存在");
        }
        return message;
    }

    private void validateCreate(MessageCreateRequest request) {
        if (MessageKind.of(request.getMessageKind()) == null) {
            throw new DomainException("消息类型非法");
        }
        validateContent(request.getCategory(), request.getActionType(),
                request.getLinkUrl(), request.getTitle());
        validateExpire(request.getExpireTime(), null);
        validateTargetUserType(request.getTargetUserType());
        validateAudience(request.getAudienceType(), request.getAudienceValue(), request.getTargetUserType());
        validateLength(request.getBizType(), 32, "业务类型");
        validateLength(request.getBizId(), 64, "业务单据ID");
        validateLength(request.getIdempotentKey(), 64, "幂等键");
    }

    /**
     * 内容类字段校验（创建 / 编辑共用）：分类、打开动作、跳转地址、标题长度。
     * <p>
     * 编辑走同一份校验，避免“新建被拦、编辑却能写进去”的口径分裂。
     */
    private void validateContent(Integer category, Integer actionType, String linkUrl, String title) {
        if (MessageCategory.of(category) == null) {
            throw new DomainException("业务分类非法");
        }
        ActionType action = ActionType.of(actionType);
        if (action == null) {
            throw new DomainException("打开动作非法");
        }
        if (action == ActionType.CONFIRM) {
            throw new DomainException("需确认动作暂不支持");
        }
        if (action == ActionType.LINK && StringUtil.isBlank(linkUrl)) {
            throw new DomainException("跳转动作需填写跳转地址");
        }
        if (StringUtil.isBlank(title)) {
            throw new DomainException("标题不能为空");
        }
        validateLength(title.trim(), 128, "标题");
        validateLength(linkUrl, 512, "跳转地址");
    }

    /**
     * 失效时间校验：空为永久；新设置的时间必须晚于当前。
     * <p>
     * {@code existing} 是库里的旧值：编辑一条已过期的历史消息时，原样带回允许保存，
     * 否则连改标题都会被拦。
     */
    private void validateExpire(LocalDateTime expireTime, LocalDateTime existing) {
        if (expireTime == null) {
            return;
        }
        if (expireTime.equals(existing)) {
            return;
        }
        if (!expireTime.isAfter(LocalDateTime.now())) {
            throw new DomainException("失效时间必须晚于当前时间");
        }
    }

    /**
     * 跳转地址归一化并做协议白名单：只允许 http / https，阻断 javascript:、data: 等可执行协议。
     */
    private String normalizeLinkUrl(String linkUrl) {
        if (StringUtil.isBlank(linkUrl)) {
            return null;
        }
        String trimmed = linkUrl.trim();
        URI uri;
        try {
            uri = URI.create(trimmed);
        } catch (IllegalArgumentException e) {
            throw new DomainException("跳转地址格式非法");
        }
        String scheme = uri.getScheme();
        if (scheme == null
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || StringUtil.isBlank(uri.getHost())) {
            throw new DomainException("跳转地址仅支持 http/https 链接");
        }
        return trimmed;
    }

    private void validateLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new DomainException(field + "长度不能超过" + max);
        }
    }

    private void requireAffected(boolean affected) {
        if (!affected) {
            throw new DomainException("消息不存在或已被删除");
        }
    }

    private void capPageSize(Page<?> page) {
        if (page.getSize() == Page.SIZE_SKIP_LIMIT || page.getSize() > MAX_PAGE_SIZE) {
            page.setSize(20);
        }
    }

    /**
     * 校验目标用户类型（对齐 common 的 UserType 取值）。
     */
    private void validateTargetUserType(Integer targetUserType) {
        if (!UserType.CUSTOMER.getValue().equals(targetUserType)
                && !UserType.STAFF.getValue().equals(targetUserType)) {
            throw new DomainException("目标用户类型非法");
        }
    }

    /**
     * 校验受众取值（一期支持 1-全体 / 2-角色 / 3-商户）。
     * <p>
     * 「仅平台可指定商户」由调用方统一走 {@link #requirePlatformStaff()} 保证，此处不再重复校验身份。
     */
    private void validateAudience(Integer audienceType, List<String> audienceValue, Integer targetUserType) {
        AudienceType type = AudienceType.of(audienceType);
        if (type == null) {
            throw new DomainException("受众类型非法");
        }
        if (type == AudienceType.PERSON || type == AudienceType.FOLLOWER) {
            throw new DomainException("该受众类型暂不支持");
        }
        if (type == AudienceType.ROLE) {
            if (!UserType.STAFF.getValue().equals(targetUserType)) {
                throw new DomainException("指定角色仅适用于员工受众");
            }
            if (CollectionUtil.isEmpty(audienceValue)) {
                throw new DomainException("请选择接收角色");
            }
            // 存的是角色 ID：编码在商户内唯一、跨商户会重名，按编码匹配会误伤别家店
            for (String value : audienceValue) {
                if (value == null || !value.trim().matches("\\d+")) {
                    throw new DomainException("指定角色的受众取值必须是角色ID: " + value);
                }
            }
        }
        if (type == AudienceType.MERCHANT) {
            if (!UserType.STAFF.getValue().equals(targetUserType)) {
                throw new DomainException("指定商户仅适用于员工受众");
            }
            if (CollectionUtil.isEmpty(audienceValue)) {
                throw new DomainException("请选择接收商户");
            }
        }
        // 顾客受众一期只有「全体」一个广播入口，避免误发越权
        if (UserType.CUSTOMER.getValue().equals(targetUserType) && type != AudienceType.ALL) {
            throw new DomainException("顾客受众一期仅支持全体");
        }
    }

    private void fillSender(Message message, UserInfo userInfo) {
        message.setSenderMerchantId(userInfo.getMerchantId());
        message.setSenderId(userInfo.getSid());
        message.setSenderName(userInfo.getUsername());
        message.setCreateBy(userInfo.getSid());
        message.setUpdateBy(userInfo.getSid());
    }

    private UserInfo requirePlatformStaff() {
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo == null || !userInfo.isPlatformStaff()) {
            throw new DomainException("仅平台员工可管理消息");
        }
        return userInfo;
    }
}
