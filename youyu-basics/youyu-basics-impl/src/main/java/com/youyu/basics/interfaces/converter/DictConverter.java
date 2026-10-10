package com.youyu.basics.interfaces.converter;

import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

/**
 * 字典视图转换器
 * <p>
 * 暂无 Dict 领域模型，预留转换器接口。待 Dict 功能实现后补充具体转换方法。
 *
 * @author LiuWei
 * @since 2026/10/10
 */
@Mapper
public interface DictConverter {

    DictConverter INSTANCE = Mappers.getMapper(DictConverter.class);
}