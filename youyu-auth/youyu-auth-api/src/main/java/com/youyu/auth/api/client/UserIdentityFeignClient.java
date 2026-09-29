package com.youyu.auth.api.client;

import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 用户身份创建 Feign 客户端（服务间调用）
 */
@FeignClient(name = "auth-service", contextId = "userIdentityFeignClient",
        path = "/internal/auth/user", url = "${service.url.auth-service:}")
public interface UserIdentityFeignClient {

    /**
     * 创建用户身份
     */
    @PostMapping("/createIdentity")
    Result<CreateUserIdentityResponse> createUserIdentity(@RequestBody CreateUserIdentityRequest request);
}
