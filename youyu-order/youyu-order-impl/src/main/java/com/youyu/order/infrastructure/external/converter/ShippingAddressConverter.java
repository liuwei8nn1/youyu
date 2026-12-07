package com.youyu.order.infrastructure.external.converter;

import com.youyu.order.api.dto.ShippingAddressDTO;
import com.youyu.order.domain.model.ShippingAddress;
import com.youyu.user.api.dto.AddressDTO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/** 外部地址转换为订单地址快照，builder 统一经过值对象工厂。 */
@Mapper
public interface ShippingAddressConverter {

    ShippingAddressConverter INSTANCE = Mappers.getMapper(ShippingAddressConverter.class);

    ShippingAddress toDomain(AddressDTO address);

    ShippingAddress toDomain(ShippingAddressDTO address);
}
