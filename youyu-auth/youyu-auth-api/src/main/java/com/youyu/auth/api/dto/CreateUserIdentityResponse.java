package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创建用户身份响应DTO
 * <p>
 * <b>注意 {@link #identityId} 是 {@code yy_user_identity.id}，不是 {@code yy_user.id}</b>。
 * 一个业务用户（{@code userId}）可以有多套身份（顾客 / 员工），
 * 权限、密码、角色关联全部挂在<b>身份</b>上，所以对外接口回的是身份主键。
 * 调用方拿它去填 {@code yy_employee.identity_id}，不要塞进 {@code userId} 字段。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateUserIdentityResponse {
    /**
     * 用户身份ID（{@code yy_user_identity.id}）
     * <p>
     * 调用方应命名为 {@code identityId}，避免与「业务用户ID」混淆。
     */
    private Long identityId;

    /**
     * 用户名
     */
    private String username;
}
