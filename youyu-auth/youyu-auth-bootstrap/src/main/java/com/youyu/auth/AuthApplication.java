package com.youyu.auth;

import com.youyu.framework.BaseApplication;
import com.youyu.user.api.client.UserFeignClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@MapperScan("com.youyu.auth.infrastructure.persistence.mapper")
// 这里<b>故意不</b>声明 AuthFeignClient。
// auth-service 自己带了 @Permission 的接口也要走 AuthServiceClient 回源取权限码，
// 若在这里声明 AuthFeignClient 就会变成「Feign 调自己」：
//   dev  靠 service.url.auth-service=http://localhost:9001 直连自己；
//   prod 没配 url 时按 name=auth-service 走 Nacos 发现，命中的还是自己。
// 而启动期 Tomcat 端口还没起来，自调用必然失败（表现为启动日志里一串 500）。
// 现在由 auth-impl 的 AuthLocalFeignClientConfig 提供一个进程内实现（直接调领域服务），
// 切面照常工作，链路不再出网。
// 该 Bean 由 @Configuration 提前注册（@ConditionalOnBean 在配置类解析阶段求值，
// 普通 @Component 来得及不及），不变量由 AuthPermissionWiringVerifier 在启动时守着。
@EnableFeignClients(clients = {UserFeignClient.class})
// proxyTargetClass=true 强制 CGLIB，与 Spring Boot AopAutoConfiguration 的默认行为一致。
// 两个原因：① @annotation/@within 切点对 JDK 代理不可靠；
// ② PermissionCheckAspect 解析类级注解时取 joinPoint.getTarget().getClass()
//    并用 ClassUtils.getUserClass 剥回真实类型，依赖 CGLIB 目标对象语义。
@EnableAspectJAutoProxy(proxyTargetClass = true)
public class AuthApplication extends BaseApplication {
    public static void main(String[] args) {
        startup(AuthApplication.class, args);
    }
}
