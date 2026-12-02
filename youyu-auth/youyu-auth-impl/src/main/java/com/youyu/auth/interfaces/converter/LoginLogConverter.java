package com.youyu.auth.interfaces.converter;

import com.youyu.auth.domain.model.LoginLog;
import com.youyu.auth.interfaces.vo.LoginLogVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 登录日志转换器
 */
@Mapper
public interface LoginLogConverter {

    LoginLogConverter INSTANCE = Mappers.getMapper(LoginLogConverter.class);

    LoginLogVO toLoginLogVO(LoginLog log);
}
