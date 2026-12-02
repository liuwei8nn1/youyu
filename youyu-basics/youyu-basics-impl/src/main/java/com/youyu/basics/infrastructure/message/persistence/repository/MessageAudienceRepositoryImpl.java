package com.youyu.basics.infrastructure.message.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.youyu.basics.domain.message.model.MessageAudience;
import com.youyu.basics.domain.message.repository.MessageAudienceRepository;
import com.youyu.basics.infrastructure.message.persistence.converter.MessageAudienceDOConverter;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageAudienceDO;
import com.youyu.basics.infrastructure.message.persistence.mapper.MessageAudienceMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 消息指定人员名单仓储实现。
 */
@Repository
public class MessageAudienceRepositoryImpl
        extends BaseRepositoryImpl<MessageAudienceDO, MessageAudienceMapper, Long>
        implements MessageAudienceRepository {

    @Override
    public void saveBatch(Long messageId, List<MessageAudience> audiences) {
        if (messageId == null || audiences == null || audiences.isEmpty()) {
            return;
        }
        List<MessageAudienceDO> dos = audiences.stream()
                .map(a -> {
                    MessageAudienceDO messageAudienceDO = MessageAudienceDOConverter.INSTANCE.toDO(a);
                    messageAudienceDO.setMessageId(messageId);
                    return messageAudienceDO;
                })
                .toList();
        super.saveBatch(dos);
    }

    @Override
    public List<MessageAudience> findByMessageId(Long messageId) {
        List<MessageAudienceDO> dos = this.selectList(new SmartQueryWrapper<MessageAudienceDO>()
                .eq(MessageAudienceDO.MESSAGE_ID, messageId));
        return dos.stream().map(MessageAudienceDOConverter.INSTANCE::toModel).toList();
    }

    @Override
    public void deleteByMessageId(Long messageId) {
        baseDao.delete(new QueryWrapper<MessageAudienceDO>()
                .eq(MessageAudienceDO.MESSAGE_ID, messageId));
    }
}
