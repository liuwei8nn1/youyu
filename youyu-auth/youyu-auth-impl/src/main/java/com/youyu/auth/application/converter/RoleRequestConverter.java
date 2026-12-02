package com.youyu.auth.application.converter;

import com.youyu.auth.application.dto.CreateRoleRequest;
import com.youyu.auth.application.dto.UpdateRoleRequest;
import com.youyu.auth.domain.command.CreateRoleCmd;
import com.youyu.auth.domain.command.UpdateRoleCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 角色入参 → 领域命令转换器。
 */
@Mapper
public interface RoleRequestConverter {

    RoleRequestConverter INSTANCE = Mappers.getMapper(RoleRequestConverter.class);

    CreateRoleCmd toCreateCmd(CreateRoleRequest request);

    UpdateRoleCmd toUpdateCmd(UpdateRoleRequest request);
}
