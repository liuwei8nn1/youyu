package com.youyu.auth.sdk.autoconfigure;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.sdk.AuthServiceClient;
import com.youyu.auth.sdk.aspect.PermissionCheckAspect;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Auth Service SDK 自动配置
 * <p>
 * 装配两件事：{@link AuthServiceClient} 和 {@link PermissionCheckAspect}。
 * 注册在 {@code META-INF/spring/...AutoConfiguration.imports} 里，因此
 * <b>在所有用户配置与组件扫描之后才处理</b> —— 这正是 {@link ConditionalOnBean}
 * 能可靠看到 {@link AuthFeignClient} Bean 定义的前提。
 * <p>
 * <b>触发条件：容器里存在 {@link AuthFeignClient} 类型的 Bean。</b>
 * 这一点很关键 —— {@code PermissionCheckAspect} 是 {@code @Permission} 生效的唯一来源，
 * 条件不满足时切面不装配，于是<b>所有 {@code @Permission} 静默失效</b>：
 * 接口照常放行，不报错、不打日志。所以业务方必须保证这个 Bean 存在：
 * <ul>
 *   <li><b>其他服务</b>：{@code @EnableFeignClients} 里显式声明 {@code AuthFeignClient}，
 *       由 OpenFeign 生成代理实现（走 HTTP，回源 auth-service 的
 *       {@code /internal/auth/permission}）</li>
 *   <li><b>auth-service 自己</b>：不能声明成 Feign 客户端（那是「自己 HTTP 调自己」），
 *       由 auth-impl 的 {@code AuthPermissionInternalController} 提供进程内实现
 *       （服务端 Controller 直接 {@code implements AuthFeignClient}，调它就是本地方法调用）</li>
 * </ul>
 * <p>
 * <b>为什么不用 {@code @ConditionalOnClass} 代替 {@code @ConditionalOnBean}</b>：
 * {@code AuthFeignClient} 就在 auth-api 里，只要引了 auth-sdk 它必然在 classpath 上，
 * {@code @ConditionalOnClass} 恒为 true —— 那样所有引了 SDK 的服务都会装配切面，
 * 然后因为找不到 Bean 而启动失败。必须判断「Bean 是否真的被注册」。
 * <p>
 * <b>静默失效的兜底</b>：光靠条件判断不够（配错了只有「权限没生效」这一个症状，
 * 很难联想到自动配置），所以各服务启动时另有断言检查
 * {@code PermissionCheckAspect} 是否在容器里，见
 * {@link com.youyu.auth.sdk.autoconfigure.AuthPermissionWiringVerifier}。
 */
@AutoConfiguration
@ConditionalOnClass(AuthFeignClient.class)
@ConditionalOnBean(AuthFeignClient.class)
public class AuthServiceSdkAutoConfiguration {

    /**
     * 注册权限检查切面
     * <p>
     * 缺它 = {@code @Permission} 全部失效，所以用
     * {@link ConditionalOnMissingBean} 允许业务方替换成自己的切面。
     */
    @Bean
    @ConditionalOnMissingBean
    public PermissionCheckAspect permissionCheckAspect(AuthServiceClient authServiceClient) {
        return new PermissionCheckAspect(authServiceClient);
    }

    /**
     * 注册 SDK 客户端
     * <p>
     * {@code AuthFeignClient} 由调用方提供（Feign 代理或进程内实现），
     * 本类只负责把它包成带 Caffeine 权限缓存的 {@link AuthServiceClient}。
     */
    @Bean
    @ConditionalOnMissingBean
    public AuthServiceClient authServiceClient(AuthFeignClient authFeignClient) {
        return new AuthServiceClient(authFeignClient);
    }
}
