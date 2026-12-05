package com.youyu.auth.api.client;

import com.youyu.auth.api.dto.ReplaceUserRolesRequest;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 用户-角色内部接口 Feign 客户端（服务间调用）
 */
@FeignClient(name = "auth-service", contextId = "authUserRoleFeignClient",
        path = "/internal/auth/user-role", url = "${service.url.auth-service:}")
public interface AuthUserRoleFeignClient {

    /**
     * 幂等替换用户角色（差集增删 + 提交后失效权限缓存）
     */
    @PostMapping("/replace")
    Result<Void> replaceRoles(@RequestBody ReplaceUserRolesRequest request);

    /**
     * 查询用户已分配的角色ID
     */
    @GetMapping("/roles")
    Result<List<Long>> getRoleIds(@RequestParam("identityId") Long identityId);
}
