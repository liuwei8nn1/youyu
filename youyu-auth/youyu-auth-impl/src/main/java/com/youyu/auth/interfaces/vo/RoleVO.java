package com.youyu.auth.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RoleVO {
    private Long id;
    private String roleCode;
    private String roleName;
    private String description;
    /** 用户类型: 1-顾客, 2-员工 */
    private Integer userType;
    /** 所属商户ID: 0-平台 */
    private Long merchantId;
    /** 是否系统内置: 0-否, 1-是（内置角色禁删、禁改菜单） */
    private Integer builtin;
    /** 数据权限: 1-全部, 2-本部门, 3-本部门及下级, 4-仅本人, 5-指定商户 */
    private Integer dataScope;
    private Integer status;
    private Integer sortOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
