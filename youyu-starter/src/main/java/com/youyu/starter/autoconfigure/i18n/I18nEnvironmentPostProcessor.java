package com.youyu.starter.autoconfigure.i18n;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 国际化配置默认值
 * <p>
 * Spring Boot 的 {@code MessageSourceAutoConfiguration} 标注了
 * {@code @AutoConfigureOrder(Ordered.HIGHEST_PRECEDENCE)}，总是最先创建名为 {@code messageSource}
 * 的 bean，其 {@code spring.messages.basename} 默认只有 {@code messages}。这会导致
 * {@link I18nAutoConfiguration} 中 {@code @ConditionalOnMissingBean} 的 MessageSource 被跳过，
 * 而 Boot 创建的 MessageSource 加载不到 {@code base} 下的通用文案（如 {@code message.success}），
 * 最终由 {@code I18N.msg} 兜底返回 code 本身。
 * <p>
 * 这里在 environment 准备阶段追加一组最低优先级的默认值，让 Boot 创建的 MessageSource 默认加载
 * {@code base} + {@code messages}，并保持与原先 starter 内嵌 MessageSource 一致的行为。
 * 本地 application.yml 与 Nacos 中的显式配置优先级更高，会逐项覆盖这里的默认值。
 */
public class I18nEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

	private static final String PROPERTY_SOURCE_NAME = "youyuI18nDefaults";

	@Override
	public int getOrder() {
		// 晚于 ConfigDataEnvironmentPostProcessor（本地配置文件加载），保证默认值处于最低优先级
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		Map<String, Object> defaults = new LinkedHashMap<>();
		defaults.put("spring.messages.basename", "base,messages");
		defaults.put("spring.messages.encoding", "UTF-8");
		defaults.put("spring.messages.fallback-to-system-locale", "false");
		defaults.put("spring.messages.use-code-as-default-message", "true");
		environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
	}
}
