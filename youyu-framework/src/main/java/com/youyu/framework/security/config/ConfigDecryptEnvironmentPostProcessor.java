package com.youyu.framework.security.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 启动期的配置解密处理器（主入口）
 * <p>
 * 执行时机是 {@link EnvironmentPostProcessor} 阶段，order 取
 * {@link Ordered#LOWEST_PRECEDENCE} —— 这是<b>刻意</b>的，不是随手写的：
 * Spring Boot 的 {@code ConfigDataEnvironmentPostProcessor}（order = {@code HIGHEST_PRECEDENCE + 10}）
 * 先跑，负责加载 jar 内 {@code application.yml}、外部 location、以及
 * {@code spring.config.import: nacos:...} 声明的远程配置；本类最后跑，此时这些源都已在
 * environment 里，一轮遍历即可全部解密，不需要为「本地配置」和「Nacos 配置」写两套逻辑。
 * <p>
 * 例外：老式 bootstrap 上下文（引了 {@code spring-cloud-starter-bootstrap} 的那种）里，
 * Nacos 由 {@code PropertySourceBootstrapConfiguration} 在 ApplicationContextInitializer
 * 阶段才插入 environment，本类看不到，那种情况由
 * {@link ConfigDecryptApplicationContextInitializer} 兜底。本项目用 {@code spring.config.import}
 * （ConfigData），不走这条路。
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
