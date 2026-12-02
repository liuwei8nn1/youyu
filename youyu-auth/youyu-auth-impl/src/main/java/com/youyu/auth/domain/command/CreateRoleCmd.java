package com.youyu.auth.domain.command;

/**
 * 创建角色参数。
 */
public record CreateRoleCmd(String roleCode,
                            String roleName,
                            String description,
                            Integer userType,
                            Integer scope,
                            Integer sortOrder) {
}
