package com.youyu.user.application.converter;

import com.youyu.user.application.dto.UserQueryRequest;
import com.youyu.user.domain.query.UserQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 用户查询入参 → 领域查询对象转换器
 */
@Mapper
public interface UserQueryConverter {

    UserQueryConverter INSTANCE = Mappers.getMapper(UserQueryConverter.class);

    UserQuery toQuery(UserQueryRequest request);
}
