package com.youyu.user.application.converter;

import com.youyu.user.application.dto.AddAddressRequest;
import com.youyu.user.application.dto.UpdateAddressRequest;
import com.youyu.user.domain.command.CreateAddressCmd;
import com.youyu.user.domain.command.UpdateAddressCmd;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 收货地址入参 → 领域命令转换器。
 */
@Mapper
public interface AddressRequestConverter {

    AddressRequestConverter INSTANCE = Mappers.getMapper(AddressRequestConverter.class);

    @Mapping(target = "userId", source = "userId")
    CreateAddressCmd toCreateCmd(AddAddressRequest request, Long userId);

    UpdateAddressCmd toUpdateCmd(UpdateAddressRequest request);
}
