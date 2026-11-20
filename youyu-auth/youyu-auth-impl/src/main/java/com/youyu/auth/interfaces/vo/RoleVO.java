package com.youyu.auth.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class RoleVO {
    private Long id;
    private String roleCode;
    private String roleName;
    private String description;
    private Integer userType;
    /** 角色作用域: 1-平台角色, 2-商户角色, 3-通用角色 */
    private Integer scope;
    private Integer status;
    private Integer sortOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
