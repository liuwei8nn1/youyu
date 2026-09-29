package com.youyu.auth.interfaces.converter;

import com.youyu.auth.api.dto.RegisterResponse;
import com.youyu.auth.interfaces.vo.RegisterVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface RegisterConverter {
    RegisterConverter INSTANCE = Mappers.getMapper(RegisterConverter.class);
    RegisterVO toRegisterVO(RegisterResponse response);
}