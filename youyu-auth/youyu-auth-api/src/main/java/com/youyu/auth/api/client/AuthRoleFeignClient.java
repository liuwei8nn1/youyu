package com.youyu.auth.api.client;

import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 角色内部接口 Feign 客户端（服务间调用）
 * <p>
 * 目前只有「按编码取角色ID」：商户开通编排需要把 {@code MERCHANT_OWNER} 分配给主账号，
 * roleId 是数据库主键，不能由调用方硬编码。
 */
@FeignClient(name = "auth-service", contextId = "authRoleFeignClient",
        path = "/internal/auth/role", url = "${service.url.auth-service:}")
public interface AuthRoleFeignClient {

    /**
     * 按角色编码查询角色ID
     *
     * @param roleCode 角色编码，如 MERCHANT_OWNER
     * @return 角色ID；不存在时 {@code data} 为空
     */
    @GetMapping("/idByCode")
    Result<Long> getRoleIdByCode(@RequestParam("roleCode") String roleCode);
}
