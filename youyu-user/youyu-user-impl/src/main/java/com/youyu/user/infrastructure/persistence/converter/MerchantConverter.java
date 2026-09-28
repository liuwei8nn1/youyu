package com.youyu.user.infrastructure.persistence.converter;

import com.youyu.user.domain.model.Merchant;
import com.youyu.user.infrastructure.persistence.entity.MerchantDO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * Merchant转换器
 */
@Mapper
public interface MerchantConverter {
    MerchantConverter INSTANCE = Mappers.getMapper(MerchantConverter.class);

    /** DO转领域模型 */
    Merchant toDomain(MerchantDO merchantDO);

    /** 领域模型转DO */
    MerchantDO toDO(Merchant merchant);
}
