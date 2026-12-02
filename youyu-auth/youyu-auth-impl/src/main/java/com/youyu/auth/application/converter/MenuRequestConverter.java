package com.youyu.auth.application.converter;

import com.youyu.auth.application.dto.CreateMenuRequest;
import com.youyu.auth.application.dto.UpdateMenuRequest;
import com.youyu.auth.domain.command.CreateMenuCmd;
import com.youyu.auth.domain.command.UpdateMenuCmd;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 菜单入参 → 领域指令转换器
 * <p>
 * 字段同名，自动映射；生成的是普通 getter/setter 调用，无反射开销。
 */
@Mapper
public interface MenuRequestConverter {

    MenuRequestConverter INSTANCE = Mappers.getMapper(MenuRequestConverter.class);

    CreateMenuCmd toCreateCmd(CreateMenuRequest request);

    UpdateMenuCmd toUpdateCmd(UpdateMenuRequest request);
}
