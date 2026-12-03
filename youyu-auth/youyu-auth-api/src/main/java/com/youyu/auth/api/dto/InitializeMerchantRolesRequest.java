package com.youyu.auth.api.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 初始化商户角色请求（内部服务调用）
 * <p>
 * 商户开通编排调用：为新商户创建三个内置角色模板，并把主账号绑到 {@code MERCHANT_OWNER}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InitializeMerchantRolesRequest {

    /** 新开通的商户ID（必须为正整数，平台自身不走本流程） */
    private Long merchantId;

    /** 商户主账号的用户身份ID（{@code yy_user_identity.id}） */
    private Long ownerIdentityId;
}
