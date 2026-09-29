package com.youyu.auth.api.client;

import java.util.List;

import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 认证服务 Feign 客户端（服务间调用）
 */
@FeignClient(name = "auth-service", contextId = "authFeignClient",
        path = "/internal/auth/permission", url = "${service.url.auth-service:}")
public interface AuthFeignClient {

    /**
     * 获取用户的权限码列表
     *
     * @param userId   用户ID
     * @param userType 用户类型
     * @return 权限码列表
     */
    @GetMapping("/getUserPermissions")
    Result<List<String>> getUserPermissions(@RequestParam("userId") Long userId,
                                             @RequestParam("userType") Integer userType);
}
