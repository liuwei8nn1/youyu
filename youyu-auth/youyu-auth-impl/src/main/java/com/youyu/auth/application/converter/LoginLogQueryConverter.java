package com.youyu.auth.application.converter;

import com.youyu.auth.application.dto.LoginLogQueryRequest;
import com.youyu.auth.domain.query.LoginLogQuery;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 登录日志查询入参 → 领域查询对象转换器。
 */
@Mapper
public interface LoginLogQueryConverter {

    LoginLogQueryConverter INSTANCE = Mappers.getMapper(LoginLogQueryConverter.class);

    LoginLogQuery toQuery(LoginLogQueryRequest request);
}
