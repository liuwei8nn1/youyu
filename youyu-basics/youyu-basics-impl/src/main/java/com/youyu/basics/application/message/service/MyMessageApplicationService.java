package com.youyu.basics.application.message.service;

import com.youyu.basics.application.message.dto.MessageReadAllRequest;
import com.youyu.basics.application.message.dto.MyMessagePageRequest;
import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.domain.message.model.MessageUnreadCount;
import com.youyu.basics.domain.message.query.MessageVisibleQuery;
import com.youyu.basics.domain.message.repository.MessageRepository;
import com.youyu.basics.domain.message.repository.MessageUserStateRepository;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.context.UserInfo;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * 用户端「我的消息」应用服务（B 端员工 / 未来 C 端顾客共用同一套读取逻辑）。
 * <p>
 * 可见性、消息类型 / 分类过滤、排序、分页、未读数、全部已读全部由 SQL 完成，
 * 应用层只做「当前页已读标记」和身份参数组装。
 */
@Slf4j
@Service
public class MyMessageApplicationService {

    /** 单页上限：挡住 pageSize=-1（框架的“不分页”语义）和超大页，避免一次拉全表 */
    private static final long MAX_PAGE_SIZE = 100;

    @Resource
    private MessageRepository messageRepository;

    @Resource
    private MessageUserStateRepository userStateRepository;

    /** 我的消息分页（不含正文） */
    public Page<Message> myPage(Page<?> page, MyMessagePageRequest request) {
        UserInfo userInfo = currentUser();
        capPageSize(page);
        MessageVisibleQuery query = query(userInfo, request.getMessageKind(), request.getCategory());
        Page<Message> result = messageRepository.pageVisible(page, query);
        List<Message> records = result.getRecords();
        if (records != null && !records.isEmpty()) {
            // 当前页一次性补已读标记，避免逐条查询
            List<Long> ids = records.stream().map(Message::getId).toList();
            Set<Long> readIds = userStateRepository.findReadMessageIds(userInfo.getSid(), ids);
            records.forEach(m -> m.setRead(readIds.contains(m.getId())));
        }
        return result;
    }

    /** 未读数（total / notice / message 三个口径，一条 SQL 聚合） */
    public MessageUnreadCount unreadCount() {
        UserInfo userInfo = currentUser();
        return messageRepository.countUnread(query(userInfo, null, null));
    }

    /** 消息详情（含正文；校验可见性并自动置读） */
    public Message detail(Long id) {
        if (id == null) {
            throw new DomainException(I18N.msg(BasicsI18nKey.MESSAGE_ID_REQUIRED));
        }
        UserInfo userInfo = currentUser();
        Message message = messageRepository.findVisibleById(id, query(userInfo, null, null));
        if (message == null) {
            throw new DomainException(I18N.msg(BasicsI18nKey.MESSAGE_NOT_FOUND_OR_FORBIDDEN));
        }
        userStateRepository.markRead(message.getId(), userInfo.getSid(), userInfo.getUserType());
        message.setRead(true);
        return message;
    }

    /** 全部已读（可按消息类型限定范围） */
    public void readAll(MessageReadAllRequest request) {
        UserInfo userInfo = currentUser();
        int rows = messageRepository.markAllRead(query(userInfo, request.getMessageKind(), null));
        log.debug("全部已读：sid={}, messageKind={}, 新增已读行数={}", userInfo.getSid(), request.getMessageKind(), rows);
    }

    private void capPageSize(Page<?> page) {
        if (page.getSize() == Page.SIZE_SKIP_LIMIT || page.getSize() > MAX_PAGE_SIZE) {
            page.setSize(20);
        }
    }

    private MessageVisibleQuery query(UserInfo userInfo, Integer messageKind, Integer category) {
        return new MessageVisibleQuery(
                userInfo.getUserType(),
                userInfo.getMerchantId(),
                userInfo.getSid(),
                userInfo.getRoleIdList(),
                messageKind,
                category);
    }

    private UserInfo currentUser() {
        UserInfo userInfo = UserContextHolder.getUserInfo();
        if (userInfo == null || userInfo.isEmpty()) {
            throw new DomainException(I18N.msg(BaseI18nKey.NOT_LOGGED_IN));
        }
        return userInfo;
    }
}
