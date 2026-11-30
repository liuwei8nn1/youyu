package com.youyu.auth.sdk.autoconfigure;

import java.lang.reflect.Method;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.sdk.aspect.PermissionCheckAspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * 启动期自检：<b>{@code @Permission} 有没有被真正接上。</b>
 * <p>
 * {@code AuthServiceSdkAutoConfiguration} 上挂着
 * {@code @ConditionalOnBean(AuthFeignClient.class)}。一旦这个条件不满足
 * （典型原因：某个服务引了 auth-sdk 却忘了在 {@code @EnableFeignClients} 里声明
 * {@code AuthFeignClient}），整个自动配置会被跳过，
 * {@link PermissionCheckAspect} 就不存在 —— 而
 * <b>{@code @Permission} 没有任何「必须配对」的语言级约束</b>：
 * 注解还在、切点还在，只是没人织入。
 * 于是所有受保护接口<b>静默变成公开接口</b>：不报错、不打日志、接口照常 200。
 * 这是权限体系里最危险的一类失效，因为它长得跟「一切正常」完全一样。
 * <p>
 * 本自检在所有单例初始化完成后运行，若发现
 * 「代码里存在 {@code @Permission} 声明，但切面不在容器里」就<b>直接让启动失败</b>，
 * 把一个线上权限漏洞换成一次启动报错。
 * <p>
 * 对不使用权限的服务零影响：它本来就没有 {@code @Permission} 声明，直接跳过。
 *
 */
public class AuthPermissionWiringVerifier implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(AuthPermissionWiringVerifier.class);

    private final ConfigurableApplicationContext applicationContext;

    public AuthPermissionWiringVerifier(ConfigurableApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void afterSingletonsInstantiated() throws BeansException {
        if (applicationContext.getBeanNamesForType(PermissionCheckAspect.class).length > 0) {
            log.debug("===========>>>>>>>权限切面装配正常");
            return;
        }

        // 切面不在。先确认代码里到底有没有 @Permission 声明，避免对「没用权限」的服务误报
        if (!hasPermissionDeclarations()) {
            log.debug("===========>>>>>>>容器内无 {}，且代码中无 @Permission 声明，无需权限自检",
                    PermissionCheckAspect.class.getSimpleName());
            return;
        }

        throw new IllegalStateException(
                "检测到 @Permission 注解但 " + PermissionCheckAspect.class.getSimpleName() + " 未装配，"
                        + "所有 @Permission 都不会生效（受保护接口将变为公开接口）。\n"
                        + "原因通常是：引入了 youyu-auth-sdk，却没有在 @EnableFeignClients 中声明 AuthFeignClient.class。\n"
                        + "请给启动类加上：@EnableFeignClients(clients = {..., AuthFeignClient.class})\n"
                        + "（auth-service 自身例外：auth-impl 的 AuthPermissionInternalController 就是该接口的实现）");
    }

    /**
     * 扫一遍 Bean 定义，看有没有 {@code @Permission} 声明
     * <p>
     * 用 {@code getType(beanName, false)} 而不是 {@code getBean}：
     * 只读类型、不初始化 Bean，自检本身不该触发任何副作用
     * （尤其不能为了检查权限而把所有单例提前拉起来）。
     * {@code false} = 不允许初始化 FactoryBean，正好也避免触发懒加载 bean。
     */
    private boolean hasPermissionDeclarations() {
        ConfigurableListableBeanFactory beanFactory = applicationContext.getBeanFactory();
        for (String beanName : beanFactory.getBeanDefinitionNames()) {
            Class<?> beanClass = resolveBeanType(beanFactory, beanName);
            if (beanClass == null) {
                continue;
            }
            if (beanClass.isAnnotationPresent(Permission.class)) {
                return true;
            }
            for (Method method : beanClass.getMethods()) {
                if (method.isAnnotationPresent(Permission.class)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 取 Bean 类型，拿不到就返回 null 跳过，而不是抛异常
     * <p>
     * 由 {@code @Bean} 方法产生的定义在类型尚未解析时可能拿不到 Class；
     * 这时跳过即可 —— 少查到一个类型的代价，远小于自检把启动搞挂的代价。
     */
    private Class<?> resolveBeanType(ConfigurableListableBeanFactory beanFactory, String beanName) {
        try {
            return beanFactory.getType(beanName, false);
        } catch (Exception e) {
            log.debug("自检时无法解析 Bean 类型，跳过: {}", beanName, e);
            return null;
        }
    }
}
