package com.youyu.order.interfaces.converter;

import com.youyu.order.api.dto.SeckillOrderCreateRequest;
import com.youyu.order.domain.command.SeckillOrderCreateCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 秒杀下单请求 → 领域命令转换器。
 */
@Mapper
public interface SeckillOrderCreateConverter {

    SeckillOrderCreateConverter INSTANCE = Mappers.getMapper(SeckillOrderCreateConverter.class);

    SeckillOrderCreateCmd toCmd(SeckillOrderCreateRequest request);
}
