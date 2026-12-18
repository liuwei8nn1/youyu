package com.youyu.framework.security.config;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 配置解密在 environment 上的实际效果。
 * <p>
 * 重点覆盖「本地 application.yml 的底层 Map 不可变」这条路 —— 早期实现只做原地 put，
 * 遇到不可变源会静默跳过：日志说解密成功，值其实还是密文，而服务因数据源懒加载照样启动，
 * 把问题推迟到第一次真正连库。
 */
class ConfigDecryptSupportTest {

	private static final String KEY = "spring.datasource.username";
	private static final String URL_KEY = "spring.datasource.url";

	@Test
	void shouldDecryptImmutableSourceByReplacingWithMutableCopy() {
		StandardEnvironment env = new StandardEnvironment();
		// Spring Boot 解析 application.yml 后，底层 Map 是 unmodifiableMap
		Map<String, Object> immutable = Collections.unmodifiableMap(new HashMap<>(Map.of(
				KEY, ConfigPropertyEncryptor.encrypt("root"),
				URL_KEY, "jdbc:postgresql://localhost:5432/youyu_db")));
		env.getPropertySources().addLast(new MapPropertySource("test-immutable", immutable));
		int before = env.getPropertySources().size();

		ConfigDecryptSupport.decryptAll(env);

		assertEquals("root", env.getProperty(KEY), "不可变源也必须能解出明文");
		assertEquals("jdbc:postgresql://localhost:5432/youyu_db", env.getProperty(URL_KEY),
				"整份复制不能丢掉未加密的配置项");
		assertEquals(before, env.getPropertySources().size(), "不应新增源，避免污染 /actuator/env 与 --debug");
		assertNotNull(env.getPropertySources().get("test-immutable"), "源名与位置必须保持不变");
		assertFalse(env.getPropertySources().contains("test-immutable-decrypted"));
	}

	@Test
	void shouldDecryptMutableSourceInPlace() {
		StandardEnvironment env = new StandardEnvironment();
		// Nacos 远程配置这类源，底层 Map 可变，应原地替换且不触发源替换
		Map<String, Object> mutable = new HashMap<>();
		mutable.put(KEY, ConfigPropertyEncryptor.encrypt("nacos-user"));
		MapPropertySource source = new MapPropertySource("test-mutable", mutable);
		env.getPropertySources().addLast(source);

		ConfigDecryptSupport.decryptAll(env);

		assertEquals("nacos-user", env.getProperty(KEY));
		// 原地写入：源对象本身都没被换掉
		assertEquals(source, env.getPropertySources().get("test-mutable"));
	}

	@Test
	void shouldLeavePlainValuesUntouched() {
		StandardEnvironment env = new StandardEnvironment();
		Map<String, Object> source = new HashMap<>();
		source.put(KEY, "root");
		source.put(URL_KEY, "jdbc:postgresql://localhost:5432/youyu_db");
		MapPropertySource original = new MapPropertySource("test-plain", source);
		env.getPropertySources().addLast(original);

		ConfigDecryptSupport.decryptAll(env);

		assertEquals("root", env.getProperty(KEY));
		// 没有密文时连源都不该碰（保持原对象引用）
		assertEquals(original, env.getPropertySources().get("test-plain"));
	}

	@Test
	void shouldBeIdempotent() {
		StandardEnvironment env = new StandardEnvironment();
		Map<String, Object> immutable = Collections.unmodifiableMap(
				new HashMap<>(Map.of(KEY, ConfigPropertyEncryptor.encrypt("root"))));
		env.getPropertySources().addLast(new MapPropertySource("test-immutable", immutable));

		// Nacos 刷新会重复触发解密
		ConfigDecryptSupport.decryptAll(env);
		int afterFirst = env.getPropertySources().size();
		ConfigDecryptSupport.decryptAll(env);
		ConfigDecryptSupport.decryptAll(env);

		assertEquals("root", env.getProperty(KEY));
		assertEquals(afterFirst, env.getPropertySources().size(), "重复解密不应改变源结构");
	}

	@Test
	void shouldKeepCommandLinePriorityHigherThanDecryptedValue() {
		StandardEnvironment env = new StandardEnvironment();
		Map<String, Object> immutable = Collections.unmodifiableMap(
				new HashMap<>(Map.of(KEY, ConfigPropertyEncryptor.encrypt("root"))));
		env.getPropertySources().addLast(new MapPropertySource("test-immutable", immutable));
		// 命令行参数优先级最高，解密后的值不能盖过它
		env.getPropertySources().addFirst(new MapPropertySource("commandLineArgs",
				Map.of(KEY, "from-command-line")));

		ConfigDecryptSupport.decryptAll(env);

		assertEquals("from-command-line", env.getProperty(KEY), "命令行参数不应被解密值覆盖");
	}
}
