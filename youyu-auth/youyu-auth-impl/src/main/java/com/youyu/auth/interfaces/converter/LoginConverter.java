package com.youyu.auth.interfaces.converter;

import com.youyu.auth.application.dto.LoginResponse;
import com.youyu.auth.application.dto.RefreshTokenResponse;
import com.youyu.auth.interfaces.vo.LoginVO;
import com.youyu.auth.interfaces.vo.RefreshTokenVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface LoginConverter {
    LoginConverter INSTANCE = Mappers.getMapper(LoginConverter.class);
    LoginVO toLoginVO(LoginResponse response);
    RefreshTokenVO toRefreshTokenVO(RefreshTokenResponse response);
}