package com.youyu.auth.api.client;

import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * 用户身份创建 Feign 客户端（服务间调用）
 * <p>
 * 对应 auth-service 的内部接口 {@code /internal/auth/user/**}（见
 * {@code com.youyu.auth.interfaces.controller.internal.AuthIdentityInternalController}）。
 * <p>
 * <b>三处修正</b>：
 * <ol>
 *   <li>{@code name}：{@code youyu-auth} → {@code auth-service}。原值不是 Nacos 实际注册名
 *       （见 {@code youyu-auth-bootstrap} 的 {@code spring.application.name}），
 *       dev 环境靠 {@code url} 直连侥幸能通，<b>生产走服务发现必然找不到服务</b>。</li>
 *   <li>{@code path}：{@code /user} → {@code /internal/auth/user}。原路径下外部请求
 *       {@code /api/auth/user/**} 经网关剥离后会命中，等于对公网开放。</li>
 *   <li>方法路径：{@code /createUserIdentity} → {@code /createIdentity}。原值与
 *       Controller 端点差一个 {@code User}，调用必然 404；因为零调用方一直没暴露。</li>
 * </ol>
 */
@FeignClient(name = "auth-service", contextId = "userIdentityCreateApi",
        path = "/internal/auth/user", url = "${service.url.auth-service:}")
public interface UserIdentityCreateApi {

    /**
     * 创建用户身份
     */
    @PostMapping("/createIdentity")
    Result<CreateUserIdentityResponse> createUserIdentity(@RequestBody CreateUserIdentityRequest request);
}
