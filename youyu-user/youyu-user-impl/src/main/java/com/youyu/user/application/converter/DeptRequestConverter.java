package com.youyu.user.application.converter;

import com.youyu.user.application.dto.CreateDeptRequest;
import com.youyu.user.application.dto.UpdateDeptRequest;
import com.youyu.user.domain.command.CreateDeptCmd;
import com.youyu.user.domain.command.UpdateDeptCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 部门入参 → 领域命令转换器。
 */
@Mapper
public interface DeptRequestConverter {

    DeptRequestConverter INSTANCE = Mappers.getMapper(DeptRequestConverter.class);

    CreateDeptCmd toCreateCmd(CreateDeptRequest request);

    UpdateDeptCmd toUpdateCmd(UpdateDeptRequest request);
}
