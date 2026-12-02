package com.youyu.auth.domain.command;

import com.youyu.auth.domain.model.Menu;

/**
 * 创建菜单指令（领域参数对象）
 * <p>
 * 应用层把 {@code CreateMenuRequest} 转换成本对象后交给 {@link Menu#create(CreateMenuCmd)}，
 * 领域模型不依赖应用层/接口层的入参类型。
 */
public record CreateMenuCmd(
        Long parentId,
        String name,
        String path,
        String component,
        String icon,
        String permissionCode,
        Integer type,
        Integer targetUserType,
        Integer scope,
        Integer visible,
        Integer sortOrder,
        String redirect
) {
}
