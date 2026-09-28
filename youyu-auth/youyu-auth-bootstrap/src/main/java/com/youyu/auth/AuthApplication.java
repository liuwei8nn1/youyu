package com.youyu.auth;

import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.framework.BaseApplication;
import com.youyu.user.api.client.UserFeignClient;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@MapperScan("com.youyu.auth.infrastructure.persistence.mapper")
// AuthFeignClient 必须显式声明：AuthServiceSdkAutoConfiguration 用
// @ConditionalOnBean(AuthFeignClient.class) 决定是否装配 @Permission 切面。
// 不声明 → Feign 客户端 bean 不存在 → 切面不装配 → 本类里的 @Permission 全部失效。
@EnableFeignClients( clients = { UserFeignClient.class, AuthFeignClient.class })
// proxyTargetClass=true 强制 CGLIB，与 Spring Boot AopAutoConfiguration 的默认行为一致。
// 不加时 @EnableAspectJAutoProxy 默认走 JDK 代理，而 @annotation 切点对 JDK 代理不可靠。
@EnableAspectJAutoProxy(proxyTargetClass = true)
public class AuthApplication extends BaseApplication {
    public static void main(String[] args) {
        startup(AuthApplication.class, args);
    }
}
