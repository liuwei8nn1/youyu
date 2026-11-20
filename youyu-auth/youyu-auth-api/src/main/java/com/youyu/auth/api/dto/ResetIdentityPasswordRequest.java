package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 重置密码请求（内部服务调用）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResetIdentityPasswordRequest {

    /** 用户身份ID（{@code yy_user_identity.id}） */
    private Long identityId;

    /** 新密码（明文，由 auth 侧加密后落库） */
    private String newPassword;
}
