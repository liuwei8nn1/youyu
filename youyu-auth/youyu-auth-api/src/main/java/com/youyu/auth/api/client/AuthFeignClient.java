package com.youyu.auth.api.client;

import com.youyu.common.model.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * 认证服务 Feign 客户端（服务间调用）
 * <p>
 * 用于其他微服务调用 auth-service 获取用户权限信息。
 * <p>
 * <b>name 修正</b>：{@code youyu-auth} → {@code auth-service}。原值不是 Nacos 实际注册名
 * （见 {@code youyu-auth-bootstrap} 的 {@code spring.application.name}），
 * dev 环境靠 {@code url} 直连侥幸能通，<b>生产走服务发现必然找不到服务</b>。
 * <p>
 * <b>path 语义</b>：Feign 走 {@code service.url.auth-service}（服务发现/直连），
 * <b>不经过网关</b>，因此 path 必须是 Controller 的短路径，且<b>不带</b>网关的
 * {@code StripPrefix} 剥离规则。
 * <p>
 * <b>path 必须指向 internal 端点</b>（{@code /internal/auth/permission}）：
 * 本客户端是 {@code AuthServiceClient} 权限判定的回源目标，每个带
 * {@code @Permission("业务码")} 的接口鉴权时都会调它。若它指向对外端点，
 * 一方面调用方能传任意 userId 枚举别人的权限码，另一方面对外端点自己
 * 带 {@code @Permission("业务码")} 会形成「切面 → SDK → Feign → 切面」的无限递归。
 * internal 端点零 {@code @Permission}，递归环被切断。
 * <p>
 * 工作模式:
 * - 如果配置了 service.url.auth-service: 直接使用该 URL(K8s 环境,负载均衡由 K8s 处理)
 * - 如果未配置 service.url.auth-service: 使用 name 从注册中心查找(传统微服务架构,客户端负载均衡)
 */
@FeignClient(name = "auth-service", contextId = "authFeignClient", path = "/internal/auth/permission", url = "${service.url.auth-service:}")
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
