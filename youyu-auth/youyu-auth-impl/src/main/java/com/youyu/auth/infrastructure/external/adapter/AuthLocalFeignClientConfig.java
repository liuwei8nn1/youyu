package com.youyu.auth.infrastructure.external.adapter;

import java.util.List;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.application.service.RolePermissionApplicationService;
import com.youyu.common.model.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * auth-service <b>自己</b>用的 {@link AuthFeignClient} 实现：直接调领域服务，零 HTTP。
 * <p>
 * <b>为什么需要它</b>：{@link com.youyu.auth.sdk.AuthServiceClient}（SDK）通过
 * {@code AuthFeignClient} 回源取权限码。auth-service 自己也引入了 auth-sdk，
 * 自己接口上的 {@code @Permission} 同样要走这条链路，于是形成「auth-service 调自己」：
 * <ul>
 *   <li>dev：靠 {@code service.url.auth-service: http://localhost:9001} 直连自己</li>
 *   <li>prod：没配 url 时按 {@code name=auth-service} 走 Nacos 发现，<b>同样是自己</b></li>
 * </ul>
 * 自调用不是「慢一点」的问题，而是实打实的坏处：
 * <ol>
 *   <li><b>启动自依赖</b>：Tomcat 端口还没起来，Feign 就发请求 → 启动期鉴权必然失败。
 *       表现为「启动日志里一堆 getUserPermissions 500」，根因却在业务代码之外，极难定位</li>
 *   <li><b>多一跳网络 + JSON 序列化</b>：为了取一个 List 白白付一次 HTTP 往返</li>
 *   <li><b>白白要求自己暴露 internal 端点</b>：自己不需要走网络，
 *       {@code /internal/auth/permission} 存在的唯一理由就是<em>其他</em>服务要调</li>
 * </ol>
 * <p>
 * <b>为什么不干脆删掉 auth-sdk 依赖</b>：auth-service 的对外接口要用 {@code @Permission}，
 * 就得引 auth-sdk，而 auth-sdk 的
 * {@code AuthServiceSdkAutoConfiguration} 用
 * {@code @ConditionalOnBean(AuthFeignClient.class)} 决定是否装配
 * {@code PermissionCheckAspect}。保留接口并提供一个进程内实现，切面照常工作，
 * 链路却变成普通方法调用。
 * <p>
 * <b>装配顺序</b>：本类是<b>用户配置</b>（被 {@code @SpringBootApplication} 组件扫描扫到），
 * 一定早于 auth-sdk 那个 {@code AutoConfiguration.imports} 里的自动配置被处理；
 * 所以这里的 {@link AuthFeignClient} Bean 定义在
 * {@code @ConditionalOnBean} 求值时已经可见。写成内嵌 {@link Configuration} 而不是
 * 直接标 {@code @Component}，是为了让「这里提供了一个 AuthFeignClient 实现」
 * 这件事在代码结构上一目了然。{@link Lazy} 用于打破与切面之间的潜在循环依赖。
 * 该不变量由 {@code AuthPermissionWiringVerifier} 在启动时守着。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Configuration(proxyBeanMethods = false)
public class AuthLocalFeignClientConfig {

    /**
     * 进程内实现：直接委托领域服务，与 {@code AuthPermissionInternalController} 调同一个方法
     * <p>
     * 刻意<b>不</b>走 HTTP、也<b>不</b>复用 Controller，
     * 保证「自己查自己」与「别的服务查 auth」结果完全一致，
     * 不会出现「本地能过、Feign 回源过不了」的诡异差异。
     */
    @Bean
    @ConditionalOnMissingBean(AuthFeignClient.class)
    AuthFeignClient localAuthFeignClient(@Lazy RolePermissionApplicationService rolePermissionService) {
        return new LocalAuthPermissionClient(rolePermissionService);
    }
}
