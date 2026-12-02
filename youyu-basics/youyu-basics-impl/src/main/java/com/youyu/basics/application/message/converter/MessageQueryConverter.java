package com.youyu.basics.application.message.converter;

import com.youyu.basics.application.message.dto.MessagePageRequest;
import com.youyu.basics.domain.message.query.MessagePageQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 消息查询入参 → 领域查询对象转换器。
 */
@Mapper
public interface MessageQueryConverter {

    MessageQueryConverter INSTANCE = Mappers.getMapper(MessageQueryConverter.class);

    MessagePageQuery toQuery(MessagePageRequest request);
}
