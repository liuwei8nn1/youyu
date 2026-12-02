package com.youyu.auth.infrastructure.persistence.converter;

import com.youyu.auth.domain.model.Menu;
import com.youyu.auth.infrastructure.persistence.entity.MenuDO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * 菜单转换器
 */
@Mapper
public interface MenuConverter {

    MenuConverter INSTANCE = Mappers.getMapper(MenuConverter.class);

    /**
     * DO转领域模型
     */
    @Mapping(target = "children", ignore = true)
    Menu toDomain(MenuDO menuDO);

    /**
     * 领域模型转DO
     */
    @Mapping(target = "deleteTime", ignore = true)
    MenuDO toDO(Menu menu);
}
