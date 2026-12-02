package com.youyu.basics.infrastructure.message.persistence.converter;

import com.youyu.basics.domain.message.model.MessageUserState;
import com.youyu.basics.infrastructure.message.persistence.entity.MessageUserStateDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 消息用户状态 持久化对象 ↔ 领域模型 转换器。
 */
@Mapper
public interface MessageUserStateDOConverter {

    MessageUserStateDOConverter INSTANCE = Mappers.getMapper(MessageUserStateDOConverter.class);

    MessageUserState toModel(MessageUserStateDO stateDO);

    MessageUserStateDO toDO(MessageUserState state);
}
