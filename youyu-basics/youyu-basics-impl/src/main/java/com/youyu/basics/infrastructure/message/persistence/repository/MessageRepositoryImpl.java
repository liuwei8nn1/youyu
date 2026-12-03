package com.youyu.basics.infrastructure.message.persistence.repository;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.youyu.basics.domain.message.model.Message;
import com.youyu.basics.domain.message.model.MessageUnreadCount;
import com.youyu.basics.domain.message.query.MessagePageQuery;
import com.youyu.basics.domain.message.query.MessageVisibleQuery;
import com.youyu.basics.domain.message.repository.MessageRepository;
import com.youyu.basics.infrastructure.message.persistence.converter.MessageDOConverter;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageDO;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageUnreadCountDO;
import com.youyu.basics.infrastructure.message.persistence.mapper.MessageMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

/**
 * 消息仓储实现。
 * <p>
 * 不继承 {@code MerchantScopedRepositoryImpl}：消息可见性是
 * {@code sender_merchant_id IN (0, 当前商户)} 的 OR 语义，非单商户等值；
 * 用户端查询的可见性条件统一在 {@link MessageMapper} 的 SQL 片段里拼接。
 */
@Repository
public class MessageRepositoryImpl
        extends BaseRepositoryImpl<MessageDO, MessageMapper, Long>
        implements MessageRepository {

    @Override
    public void save(Message message) {
        MessageDO messageDO = MessageDOConverter.INSTANCE.toDO(message);
        super.save(messageDO);
        // 回填自增主键，便于应用层日志与后续操作
        message.setId(messageDO.getId());
    }

    @Override
    public boolean update(Message message) {
        return super.update(MessageDOConverter.INSTANCE.toDO(message)) > 0;
    }

    @Override
    public Message findById(Long id) {
        MessageDO messageDO = baseDao.selectById(id);
        return messageDO == null ? null : MessageDOConverter.INSTANCE.toModel(messageDO);
    }

    @Override
    public Page<Message> pageQuery(Page<?> page, MessagePageQuery query) {
        Page<MessageDO> doPage = this.selectPage(page, conditions(query));
        return doPage.transform(MessageDOConverter.INSTANCE::toModel);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Page<Message> pageVisible(Page<?> page, MessageVisibleQuery query) {
        Page<MessageDO> doPage = (Page<MessageDO>) baseDao.selectVisiblePage(
                (IPage<MessageDO>) page,
                query.userType(), query.merchantId(), query.sid(), query.roleIds(),
                query.messageKind(), query.category());
        return doPage.transform(MessageDOConverter.INSTANCE::toModel);
    }

    @Override
    public Message findVisibleById(Long id, MessageVisibleQuery query) {
        MessageDO messageDO = baseDao.selectVisibleById(
                id, query.userType(), query.merchantId(), query.sid(), query.roleIds(),
                query.messageKind(), query.category());
        return messageDO == null ? null : MessageDOConverter.INSTANCE.toModel(messageDO);
    }

    @Override
    public MessageUnreadCount countUnread(MessageVisibleQuery query) {
        MessageUnreadCountDO countDO = baseDao.countUnread(
                query.userType(), query.merchantId(), query.sid(), query.roleIds(),
                query.messageKind(), query.category());
        int notice = toInt(countDO == null ? null : countDO.getNoticeCount());
        int message = toInt(countDO == null ? null : countDO.getMessageCount());
        return new MessageUnreadCount(notice + message, notice, message);
    }

    @Override
    public int markAllRead(MessageVisibleQuery query) {
        return baseDao.markAllRead(
                query.userType(), query.merchantId(), query.sid(), query.roleIds(),
                query.messageKind(), query.category());
    }

    @Override
    public boolean existsByIdempotentKey(String idempotentKey) {
        if (idempotentKey == null || idempotentKey.isBlank()) {
            return false;
        }
        return exists(MessageDO.IDEMPOTENT_KEY, idempotentKey);
    }

    @Override
    public boolean removeById(Long id) {
        return super.deleteById(id);
    }

    private SmartQueryWrapper<MessageDO> conditions(MessagePageQuery query) {
        return new SmartQueryWrapper<MessageDO>()
                .eq(MessageDO.MESSAGE_KIND, query.messageKind())
                .eq(MessageDO.CATEGORY, query.category())
                .eq(MessageDO.STATUS, query.status())
                .eq(MessageDO.TARGET_USER_TYPE, query.targetUserType())
                .like(MessageDO.TITLE, query.title())
                .between(MessageDO.PUBLISH_TIME, query.startTime(), query.endTime())
                // 草稿没有 publish_time，按创建时间排才能让草稿留在首屏
                .orderByDesc(MessageDO.CREATE_TIME)
                .orderByDesc(MessageDO.ID);
    }

    private int toInt(Long value) {
        return value == null ? 0 : Math.toIntExact(value);
    }
}
