package com.youyu.framework.security.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 本地配置文件（application.yml / bootstrap.yml 等）的敏感配置解密处理器
 * <p>
 * 注意执行时机：EnvironmentPostProcessor 运行于 environment prepared 阶段，
 * 此时 Nacos 远程配置尚未加载（其由 spring-cloud 的 PropertySourceBootstrapConfiguration
 * 在之后的 ApplicationContextInitializer 阶段才插入 environment），
 * 远程配置的解密由 {@link ConfigDecryptApplicationContextInitializer} 负责。
 * 两者共用的解密逻辑见 {@link ConfigDecryptSupport}。
 */
public class ConfigDecryptEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		ConfigDecryptSupport.decryptAll(environment);
	}
}
