package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创建用户身份响应DTO
 * <p>
 * <b>注意 {@link #identityId} 是 {@code yy_user_identity.id}，不是 {@code yy_user.id}</b>。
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

    /** 用户名 */
    private String username;
}
