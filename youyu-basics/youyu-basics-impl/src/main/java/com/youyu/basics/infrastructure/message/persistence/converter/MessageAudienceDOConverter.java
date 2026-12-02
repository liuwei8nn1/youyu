package com.youyu.basics.infrastructure.message.persistence.converter;

import com.youyu.basics.domain.message.model.MessageAudience;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageAudienceDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 消息名单 持久化对象 ↔ 领域模型 转换器。
 */
@Mapper
public interface MessageAudienceDOConverter {

    MessageAudienceDOConverter INSTANCE = Mappers.getMapper(MessageAudienceDOConverter.class);

    MessageAudience toModel(MessageAudienceDO audienceDO);

    MessageAudienceDO toDO(MessageAudience audience);
}
