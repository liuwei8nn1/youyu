package com.youyu.seckill.application.converter;

import com.youyu.order.api.dto.ShippingAddressDTO;
import com.youyu.user.api.dto.AddressDTO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/** 用户地址转换为秒杀订单消息的独立快照。 */
@Mapper
public interface ShippingAddressConverter {

    ShippingAddressConverter INSTANCE = Mappers.getMapper(ShippingAddressConverter.class);

    ShippingAddressDTO toSnapshot(AddressDTO address);
}
