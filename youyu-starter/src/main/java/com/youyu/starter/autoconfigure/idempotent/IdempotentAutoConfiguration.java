package com.youyu.starter.autoconfigure.idempotent;

import com.youyu.framework.idempotent.IdempotentProperties;
import com.youyu.framework.idempotent.IdempotentService;
import com.youyu.framework.idempotent.aspect.IdempotentAspect;
import com.youyu.framework.idempotent.controller.IdempotentController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * 幂等组件自动配置
 * <p>
 * 注册 {@link IdempotentService}、{@link IdempotentAspect} 与 {@link IdempotentController}，
 * 提供基于一次性 token 的接口幂等能力：{@code @Idempotent} 注解方法在首次提交时消费 token 放行，
 * 重复提交拦截拒绝。
 * <p>
 * 配置（application.yml）：
 * <pre>{@code
 * youyu:
 *   idempotent:
 *     enabled: true       # 总开关，默认开启
 *     token-ttl: 600      # token 有效期（秒），默认 10 分钟
 * }</pre>
 * 关闭方式：{@code youyu.idempotent.enabled=false}。
 * 注：最小消费间隔是 {@code @Idempotent} 注解的 {@code minInterval} 属性（场景级），不是配置项。
 */
@Configuration(proxyBeanMethods = false)
@EnableAspectJAutoProxy(proxyTargetClass = true)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "youyu.idempotent", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(IdempotentProperties.class)
public class IdempotentAutoConfiguration {

	@Bean
	public IdempotentService idempotentService(IdempotentProperties properties) {
		return new IdempotentService(properties);
	}

	@Bean
	public IdempotentAspect idempotentAspect(IdempotentService idempotentService) {
		return new IdempotentAspect(idempotentService);
	}

	@Bean
	public IdempotentController idempotentController(IdempotentService idempotentService) {
		return new IdempotentController(idempotentService);
	}
}
