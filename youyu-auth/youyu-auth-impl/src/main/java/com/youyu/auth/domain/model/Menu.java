package com.youyu.auth.domain.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.youyu.auth.api.model.MenuType;
import com.youyu.auth.domain.command.CreateMenuCmd;
import com.youyu.auth.domain.command.UpdateMenuCmd;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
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
     * 归属作用域: 1-仅平台, 2-平台与商户（只有两态）
     * <p>
     * 只回答「这个菜单能不能授给商户角色」，与角色归属（{@code yy_sys_role.merchant_id}）无关。
     * 新增菜单默认 {@code 1}；对商户开放必须显式标 {@code 2}，并在 {@code yy_merchant_menu} 里勾给目标商户。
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
     * 创建菜单（未落库）
     * <p>
     * 默认值属于业务规则，统一收敛在领域层：无父级挂根节点、默认页面菜单、
     * 面向客户端、**仅平台可授**（对商户开放是显式动作）、显示且启用、排序 0。
     */
    public static Menu create(CreateMenuCmd cmd) {
        Menu menu = new Menu();
        menu.setParentId(cmd.parentId() != null ? cmd.parentId() : 0L);
        menu.setName(cmd.name());
        menu.setPath(cmd.path());
        menu.setComponent(cmd.component());
        menu.setIcon(cmd.icon());
        menu.setPermissionCode(cmd.permissionCode());
        menu.setType(cmd.type() != null ? cmd.type() : MenuType.MENU.getValue());
        menu.setTargetUserType(cmd.targetUserType() != null
                ? cmd.targetUserType() : UserType.CUSTOMER.getValue());
        // 新增菜单默认「仅平台」：对商户开放是显式动作，不能靠默认值放开
        menu.setScope(cmd.scope() != null ? cmd.scope() : RoleScope.PLATFORM.getValue());
        menu.setVisible(cmd.visible() != null ? cmd.visible() : 1);
        menu.setStatus(1);
        menu.setSortOrder(cmd.sortOrder() != null ? cmd.sortOrder() : 0);
        menu.setRedirect(cmd.redirect());
        menu.initTime(LocalDateTime.now());
        return menu;
    }

    /**
     * 更新菜单信息
     * <p>
     * 基础字段始终覆盖（允许被清空）；归属、可见性、状态、排序为空时保留原值。
     */
    public void updateInfo(UpdateMenuCmd cmd) {
        this.name = cmd.name();
        this.path = cmd.path();
        this.component = cmd.component();
        this.icon = cmd.icon();
        this.permissionCode = cmd.permissionCode();
        if (cmd.targetUserType() != null) {
            this.targetUserType = cmd.targetUserType();
        }
        if (cmd.scope() != null) {
            this.scope = cmd.scope();
        }
        if (cmd.visible() != null) {
            this.visible = cmd.visible();
        }
        if (cmd.status() != null) {
            this.status = cmd.status();
        }
        if (cmd.sortOrder() != null) {
            this.sortOrder = cmd.sortOrder();
        }
        this.redirect = cmd.redirect();
    }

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