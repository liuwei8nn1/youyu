package com.youyu.auth.sdk.autoconfigure;

import com.youyu.auth.api.model.Permission;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * 权限装配自检自动配置
 * <p>
 * <b>刻意不带 {@code @ConditionalOnBean}</b>。它要防的正是
 * {@code AuthServiceSdkAutoConfiguration} 因为条件不满足而整体没被加载的情况
 * —— 那种情况下，把自检也挂在同一个条件上就等于自检也没了，永远不会报警。
 * 所以只要 SDK 在 classpath 上就一定装配它。
 * <p>
 * 真正的检查逻辑在 {@link AuthPermissionWiringVerifier}：
 * 只有在「代码里存在 {@code @Permission} 声明」且「切面不在容器里」时才让启动失败，
 * 对不使用权限的服务零影响。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@AutoConfiguration
@ConditionalOnClass(Permission.class)
public class AuthPermissionWiringAutoConfiguration {

    @Bean
    public AuthPermissionWiringVerifier authPermissionWiringVerifier(ConfigurableApplicationContext applicationContext) {
        return new AuthPermissionWiringVerifier(applicationContext);
    }
}
