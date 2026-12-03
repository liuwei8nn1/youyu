package com.youyu.auth.domain.command;

/**
 * 创建角色参数。
 * <p>
 * 不含 {@code merchantId}：归属由应用层按调用者身份写入，不接受请求体指定。
 */
public record CreateRoleCmd(String roleCode,
                            String roleName,
                            String description,
                            Integer userType,
                            Integer sortOrder) {
}
