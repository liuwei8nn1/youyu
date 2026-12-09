package com.youyu.user.infrastructure.persistence.converter;

import com.youyu.user.domain.model.Customer;
import com.youyu.user.infrastructure.persistence.entity.CustomerDO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * Customer转换器
 */
@Mapper
public interface CustomerConverter {
    CustomerConverter INSTANCE = Mappers.getMapper(CustomerConverter.class);

    /**
     * DO转领域模型
     */
    @Mapping(source = "identityId", target = "userId")
    Customer toDomain(CustomerDO customerDO);

    /**
     * 领域模型转DO
     * <p>领域模型的 {@code userId} 就是身份ID（顾客没有独立业务主体），必须显式映射，
     * 否则 MapStruct 会忽略该字段，落库时 identity_id 为空触发非空约束。</p>
     */
    @Mapping(source = "userId", target = "identityId")
    CustomerDO toDO(Customer customer);
}
