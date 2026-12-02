package com.youyu.auth.domain.command;

/**
 * 更新角色参数。
 */
public record UpdateRoleCmd(Long roleId,
                            String roleName,
                            String description,
                            Integer userType,
                            Integer sortOrder) {
}
