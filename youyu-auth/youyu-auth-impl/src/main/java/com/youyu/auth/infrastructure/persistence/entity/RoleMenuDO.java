package com.youyu.auth.infrastructure.persistence.entity;

import java.io.Serial;

import com.baomidou.mybatisplus.annotation.*;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Data;

/**
 * 角色-菜单关联数据对象
 */
@Data
@TableName("yy_sys_role_menu")
public class RoleMenuDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long roleId;
    private Long menuId;

    public static final String ROLE_ID = "role_id";
    public static final String MENU_ID = "menu_id";
}
