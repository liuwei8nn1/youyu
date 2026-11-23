package com.youyu.framework.security.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Nacos 远程配置解密初始化器
 * <p>
 * spring-cloud 的 PropertySourceBootstrapConfiguration（order = HIGHEST_PRECEDENCE + 10）
 * 在 main context 的 ApplicationContextInitializer 阶段才从 Nacos 拉取远程配置，
 * 并以 bootstrapProperties 复合源的形式 addFirst 插入 environment。
 * 本类 order 取 LOWEST_PRECEDENCE，保证在其之后执行，从而能在 Bean 初始化之前
 * 解密 Nacos 上的 {@value ConfigPropertyEncryptor#PREFIX} 密文
 * （EnvironmentPostProcessor 执行时 Nacos 配置尚未加载，处理不了远程配置）。
 */
public class ConfigDecryptApplicationContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext>, Ordered {

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void initialize(ConfigurableApplicationContext applicationContext) {
		ConfigurableEnvironment environment = applicationContext.getEnvironment();
		ConfigDecryptSupport.decryptAll(environment);
	}
}
