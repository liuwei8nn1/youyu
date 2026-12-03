package com.youyu.auth.api.client;

import com.youyu.auth.api.dto.InitializeMerchantRolesRequest;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 角色内部接口 Feign 客户端（服务间调用）
 * <p>
 * 只服务于「商户开通」编排：角色是租户私有数据，商户开通时要一次性建好自己的
 * 角色模板并把主账号绑上去，roleId 是数据库主键，不能由调用方硬编码。
 */
@FeignClient(name = "auth-service", contextId = "authRoleFeignClient",
        path = "/internal/auth/role", url = "${service.url.auth-service:}")
public interface AuthRoleFeignClient {

    /**
     * 按「商户 + 角色编码」查询角色ID
     *
     * @param merchantId 所属商户ID，0 表示平台
     * @param roleCode   角色编码，如 MERCHANT_OWNER
     * @return 角色ID；不存在时 {@code data} 为空
     */
    @GetMapping("/idByCode")
    Result<Long> getRoleIdByCode(@RequestParam("merchantId") Long merchantId,
                                 @RequestParam("roleCode") String roleCode);

    /**
     * 初始化新商户的角色模板，并把主账号绑到 {@code MERCHANT_OWNER}
     *
     * @param request 商户ID + 主账号身份ID
     * @return 主账号角色ID
     */
    @PostMapping("/initializeMerchantRoles")
    Result<Long> initializeMerchantRoles(@RequestBody InitializeMerchantRolesRequest request);

    /**
     * 删除某商户的全部角色（开通失败时的补偿）
     */
    @PostMapping("/deleteMerchantRoles")
    Result<Void> deleteMerchantRoles(@RequestParam("merchantId") Long merchantId);
}
