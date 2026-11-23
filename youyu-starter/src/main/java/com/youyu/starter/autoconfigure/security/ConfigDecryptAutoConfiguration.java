package com.youyu.starter.autoconfigure.security;

import com.youyu.framework.security.config.ConfigDecryptRefreshListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 配置解密自动配置
 * <p>
 * 注册 {@link ConfigDecryptRefreshListener}，在 Nacos 配置运行时刷新（{@link EnvironmentChangeEvent}）时
 * 重新解密密文配置。启动阶段的解密由 {@code ConfigDecryptEnvironmentPostProcessor}（本地配置）与
 * {@code ConfigDecryptApplicationContextInitializer}（Nacos 远程配置）负责，二者通过
 * {@code META-INF/spring/} 注册文件自动加载，无需在此装配。
 * <p>
 * 密文前缀：{@code yy-encr:}；密钥来源：环境变量 {@code CONFIG_ENCRYPT_KEY} / 系统属性
 * {@code config.encrypt.key}，未配置时使用本地兜底密钥（仅开发）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(EnvironmentChangeEvent.class)
public class ConfigDecryptAutoConfiguration {

	@Bean
	public ConfigDecryptRefreshListener configDecryptRefreshListener(ConfigurableEnvironment environment) {
		return new ConfigDecryptRefreshListener(environment);
	}
}
