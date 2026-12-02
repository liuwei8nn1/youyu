package com.youyu.auth.domain.model;

import java.util.ArrayList;
import java.util.List;

import com.youyu.auth.api.model.MenuType;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.*;
import lombok.experimental.Accessors;

/**
 * 菜单实体
 */
@Getter
@Setter
@Accessors(chain = true)
public class Menu extends BaseDO {

    /** 父菜单ID */
    private Long parentId;

    /** 菜单名称 */
    private String name;

    /** 路由路径 */
    private String path;

    /** 前端组件路径 */
    private String component;

    /** 图标 */
    private String icon;

    /** 关联的权限编码 */
    private String permissionCode;

    /**
     * 菜单类型: 1-目录, 2-菜单, 3-按钮
     * @see MenuType
     */
    private Integer type;

    /**
     * 目标用户类型
     * @see UserType
     */
    private Integer targetUserType;

    /**
     * 归属作用域: 1-平台, 2-商户, 3-通用
     * <p>
     * 仅用于「种子数据授权」与后台展示：新菜单按作用域落库后，
     * 商户角色可以直接按 {@code scope IN (2,3)} 授权，不必再维护 ID 区间。
     * 运行时可见性仍由 {@code yy_sys_role_menu} 关联关系决定。
     * @see com.youyu.common.enums.RoleScope
     */
    private Integer scope;

    /** 是否可见: 0-隐藏, 1-显示 */
    private Integer visible;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 排序号 */
    private Integer sortOrder;

    /** 重定向路径 */
    private String redirect;

    /** 子菜单列表(用于树形结构) */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private List<Menu> children = new ArrayList<>();

    /**
     * 是否为菜单类型
     */
    public boolean isMenu() {
        return type != null && type.equals(MenuType.MENU.getValue());
    }

    /**
     * 是否为按钮类型
     */
    public boolean isButton() {
        return type != null && type.equals(MenuType.BUTTON.getValue());
    }

    /**
     * 是否为目录类型
     */
    public boolean isDirectory() {
        return type != null && type.equals(MenuType.DIRECTORY.getValue());
    }

    /**
     * 隐藏菜单
     */
    public void hide() {
        this.visible = 0;
    }

    /**
     * 显示菜单
     */
    public void show() {
        this.visible = 1;
    }

    /**
     * 禁用菜单
     */
    public void disable() {
        this.status = 0;
    }

    /**
     * 启用菜单
     */
    public void enable() {
        this.status = 1;
    }

    /**
     * 添加子菜单
     */
    public void addChild(Menu child) {
        if (this.children == null) {
            this.children = new ArrayList<>();
        }
        this.children.add(child);
    }

    /**
     * 浅拷贝菜单，避免修改缓存中的原始对象
     * <p>
     * 用于从缓存读取菜单树后，需要独立修改 children 等引用类型字段的场景。
     * 不复制 children（由调用方自行决定 children 的值）。
     */
    public Menu shallowCopy() {
        Menu copy = new Menu();
        copy.setId(this.getId());
        copy.setParentId(this.getParentId());
        copy.setName(this.getName());
        copy.setPath(this.getPath());
        copy.setComponent(this.getComponent());
        copy.setIcon(this.getIcon());
        copy.setPermissionCode(this.getPermissionCode());
        copy.setType(this.getType());
        copy.setTargetUserType(this.getTargetUserType());
        copy.setScope(this.getScope());
        copy.setVisible(this.getVisible());
        copy.setStatus(this.getStatus());
        copy.setSortOrder(this.getSortOrder());
        copy.setRedirect(this.getRedirect());
        copy.setCreateTime(this.getCreateTime());
        copy.setUpdateTime(this.getUpdateTime());
        return copy;
    }

    /**
     * 获取子菜单列表(返回不可变列表)
     */
    public List<Menu> getChildren() {
        return children != null ? List.copyOf(children) : List.of();
    }

    /**
     * 设置子菜单列表
     */
    public void setChildren(List<Menu> children) {
        this.children = children != null ? new ArrayList<>(children) : new ArrayList<>();
    }
}