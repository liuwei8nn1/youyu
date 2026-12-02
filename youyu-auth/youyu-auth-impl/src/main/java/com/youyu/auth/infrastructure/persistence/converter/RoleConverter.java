package com.youyu.auth.infrastructure.persistence.converter;

import com.youyu.auth.domain.model.Role;
import com.youyu.auth.infrastructure.persistence.entity.RoleDO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 角色转换器
 */
@Mapper
public interface RoleConverter {

    RoleConverter INSTANCE = Mappers.getMapper(RoleConverter.class);

    /**
     * DO转领域模型
     */
    Role toDomain(RoleDO roleDO);

    /**
     * 领域模型转DO
     */
    @Mapping(target = "deleteTime", ignore = true)
    RoleDO toDO(Role role);
}
