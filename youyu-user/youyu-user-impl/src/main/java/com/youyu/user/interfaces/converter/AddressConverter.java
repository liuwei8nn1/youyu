package com.youyu.user.interfaces.converter;

import com.youyu.user.domain.model.Address;
import com.youyu.user.interfaces.vo.AddressVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface AddressConverter {

    AddressConverter INSTANCE = Mappers.getMapper(AddressConverter.class);

    AddressVO toVO(Address address);
}
