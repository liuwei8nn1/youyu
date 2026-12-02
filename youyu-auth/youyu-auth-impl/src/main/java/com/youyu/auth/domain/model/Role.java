package com.youyu.auth.domain.model;

import java.time.LocalDateTime;

import com.youyu.auth.domain.command.CreateRoleCmd;
import com.youyu.auth.domain.command.UpdateRoleCmd;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

/**
 * 角色聚合根
 */
@Getter
@Setter
@Accessors(chain = true)
public class Role extends BaseDO {

    /** 角色编码(唯一) */
    private String roleCode;

    /** 角色名称 */
    private String roleName;

    /** 角色描述 */
    private String description;

    /**
     * 用户类型: 0-UNKNOWN, 1-CUSTOMER, 2-ENTERPRISE, 3-PLATFORM
     * @see com.youyu.common.context.UserType
     */
    private Integer userType;

    /**
     * 角色作用域: 1-平台角色, 2-商户角色, 3-通用角色
     * @see com.youyu.common.enums.RoleScope
     */
    private Integer scope;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 排序号 */
    private Integer sortOrder;

    /**
     * 禁用角色
     */
    public void disable() {
        this.status = 0;
    }

    /**
     * 启用角色
     */
    public void enable() {
        this.status = 1;
    }

    /**
     * 创建角色
     *
     * @param cmd           创建参数
     * @param resolvedScope 已解析的作用域（缺省值由应用层按调用者身份决定）
     */
    public static Role create(CreateRoleCmd cmd, Integer resolvedScope) {
        Role role = new Role();
        role.roleCode = cmd.roleCode();
        role.roleName = cmd.roleName();
        role.description = cmd.description();
        role.userType = cmd.userType() != null ? cmd.userType() : UserType.STAFF.getValue();
        role.scope = resolvedScope;
        role.status = 1;
        role.sortOrder = cmd.sortOrder() != null ? cmd.sortOrder() : 0;
        role.setCreateTime(LocalDateTime.now());
        role.setUpdateTime(LocalDateTime.now());
        return role;
    }

    /**
     * 更新角色信息
     */
    public void updateInfo(UpdateRoleCmd cmd) {
        this.roleName = cmd.roleName();
        this.description = cmd.description();
        if (cmd.userType() != null) {
            this.userType = cmd.userType();
        }
        this.sortOrder = cmd.sortOrder();
    }

    /**
     * 验证角色是否可用
     */
    public void validateActive() {
        if (this.status == null || this.status != 1) {
            throw new IllegalStateException("角色已禁用，无法进行操作");
        }
    }
}
