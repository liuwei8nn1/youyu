package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 账号状态变更请求（内部服务调用）
 * <p>
 * 由 user 服务在「禁用/启用员工」时调用：user 服务先校验员工归属（商户边界），
 * 再拿 {@code identityId} 调 auth 落状态并踢掉在线设备。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateIdentityStatusRequest {

    /** 用户身份ID（{@code yy_user_identity.id}） */
    private Long identityId;

    /** true-启用，false-禁用 */
    private Boolean enabled;

    /** 禁用原因（仅禁用时使用） */
    private String reason;
}
