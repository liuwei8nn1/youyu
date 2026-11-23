package com.youyu.framework.security.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.origin.OriginTrackedValue;
import org.springframework.core.env.CompositePropertySource;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

import java.util.Map;

/**
 * 配置解密通用逻辑
 * <p>
 * 遍历 environment 的所有 PropertySource（递归进入 {@link CompositePropertySource}，
 * Nacos 远程配置整体包在名为 bootstrapProperties 的复合源里），将 {@value ConfigPropertyEncryptor#PREFIX}
 * 开头的密文原地替换为明文。
 * <p>
 * 被 {@link ConfigDecryptEnvironmentPostProcessor}（解密本地配置文件）与
 * {@link ConfigDecryptApplicationContextInitializer}（解密 Nacos 远程配置）复用。
 * 方法幂等，可重复调用。
 */
public final class ConfigDecryptSupport {

	private static final Logger log = LoggerFactory.getLogger(ConfigDecryptSupport.class);

	private ConfigDecryptSupport() {
	}

	/** 对 environment 中所有可枚举、可写的配置源执行解密 */
	public static void decryptAll(ConfigurableEnvironment environment) {
		for (PropertySource<?> propertySource : environment.getPropertySources()) {
			decrypt(propertySource);
		}
	}

	private static void decrypt(PropertySource<?> propertySource) {
		// Nacos 远程配置包在 CompositePropertySource（bootstrapProperties）里，必须递归进去
		if (propertySource instanceof CompositePropertySource composite) {
			for (PropertySource<?> source : composite.getPropertySources()) {
				decrypt(source);
			}
			return;
		}
		if (propertySource instanceof EnumerablePropertySource<?> ps && ps.getSource() instanceof Map) {
			@SuppressWarnings("unchecked")
			Map<String, Object> target = (Map<String, Object>) ps.getSource();
			decryptMap(ps, target);
		}
	}

	private static void decryptMap(EnumerablePropertySource<?> ps, Map<String, Object> target) {
		for (String name : ps.getPropertyNames()) {
			Object value = ps.getProperty(name);
			Object decrypted = null;
			if (value instanceof String text && ConfigPropertyEncryptor.isEncrypted(text)) {
				decrypted = decrypt(name, text);
			} else if (value instanceof OriginTrackedValue tracked) {
				// Spring Boot 2.4+ 的 application.yml / bootstrap.yml 属性值均为 OriginTrackedValue
				if (tracked.getValue() instanceof String text && ConfigPropertyEncryptor.isEncrypted(text)) {
					decrypted = OriginTrackedValue.of(decrypt(name, text), tracked.getOrigin());
				}
			}
			if (decrypted != null) {
				try {
					target.put(name, decrypted);
				} catch (UnsupportedOperationException e) {
					// systemEnvironment 等不可变 Map 直接 put 会抛异常，跳过该源即可
					log.warn("配置源[{}]不可写，跳过配置项[{}]解密", ps.getName(), name);
					return;
				}
			}
		}
	}

	private static String decrypt(String name, String cipherText) {
		try {
			String plain = ConfigPropertyEncryptor.decrypt(cipherText.substring(ConfigPropertyEncryptor.PREFIX.length()));
			log.info("配置项[{}]解密成功", name);
			return plain;
		} catch (RuntimeException e) {
			throw new IllegalStateException("配置项[" + name + "] 解密失败，请检查密文或密钥", e);
		}
	}
}
