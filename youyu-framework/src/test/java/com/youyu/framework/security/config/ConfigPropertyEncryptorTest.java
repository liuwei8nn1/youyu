package com.youyu.framework.security.config;

import java.util.Base64;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置加解密的基本契约。
 * <p>
 * 这里只验证「加解密本身」的性质，不启动 Spring：配置解密的装配时机
 * （EnvironmentPostProcessor / Nacos Initializer / 刷新监听）属于启动链路，不适合单测覆盖。
 * <p>
 * 要<b>生成密文</b>不用跑测试，直接用 main：
 * <pre>
 * java -cp youyu-framework/target/classes \
 *      com.youyu.framework.security.config.ConfigPropertyEncryptor '明文'
 * </pre>
 */
class ConfigPropertyEncryptorTest {

	@Test
	void shouldRoundTrip() {
		// 覆盖中文、emoji、引号、反斜杠、换行：这些都是密码/密钥里常见的字符
		String plain = "p@ss'w\"ord\\中文😀\n第二行";

		String cipher = ConfigPropertyEncryptor.encrypt(plain);

		assertTrue(cipher.startsWith(ConfigPropertyEncryptor.PREFIX), "密文必须带前缀");
		assertEquals(plain, ConfigPropertyEncryptor.decrypt(cipher.substring(ConfigPropertyEncryptor.PREFIX.length())));
		assertEquals(plain, ConfigPropertyEncryptor.maybeDecrypt(cipher));
	}

	@Test
	void shouldKeepPlainValueUntouched() {
		// 没有前缀的普通配置必须原样返回，否则会影响所有未加密的配置项
		assertFalse(ConfigPropertyEncryptor.isEncrypted("plain-password"));
		assertFalse(ConfigPropertyEncryptor.isEncrypted(null));
		assertEquals("plain-password", ConfigPropertyEncryptor.maybeDecrypt("plain-password"));
		assertNull(ConfigPropertyEncryptor.maybeDecrypt(null));
	}

	@Test
	void shouldUseFreshIvPerEncryption() {
		// 同一明文两次加密必须不同：IV 随机，否则相同密码会产生相同密文，泄露「两个环境同密码」
		String a = ConfigPropertyEncryptor.encrypt("same-password");
		String b = ConfigPropertyEncryptor.encrypt("same-password");

		assertNotEquals(a, b);
		// 但都要能解回原文
		assertEquals("same-password", ConfigPropertyEncryptor.maybeDecrypt(a));
		assertEquals("same-password", ConfigPropertyEncryptor.maybeDecrypt(b));
	}

	@Test
	void shouldRejectTamperedCipher() {
		String cipher = ConfigPropertyEncryptor.encrypt("original");
		byte[] raw = Base64.getDecoder()
				.decode(cipher.substring(ConfigPropertyEncryptor.PREFIX.length()));
		// 翻转最后一个字节：落在 GCM 的认证 tag 上
		raw[raw.length - 1] ^= 0x01;
		String tampered = ConfigPropertyEncryptor.PREFIX + Base64.getEncoder().encodeToString(raw);

		// GCM 自带完整性认证，篡改必须失败而不是返回错误明文
		assertThrows(IllegalStateException.class,
				() -> ConfigPropertyEncryptor.maybeDecrypt(tampered));
	}

	@Test
	void shouldFailOnGarbageInsteadOfSilentlyPassing() {
		// 前缀写错（比如少了冒号）不该被当成密文；真密文被截断则必须报错
		assertFalse(ConfigPropertyEncryptor.isEncrypted("yy-encrXabc"));
		assertThrows(IllegalStateException.class,
				() -> ConfigPropertyEncryptor.maybeDecrypt("yy-encr:not-base64!!"));
	}

	@Test
	void shouldExposeKeySource() {
		// 生成密文前必须能确认用的是哪把密钥，否则本地兜底密钥加密的密文拿到生产必然解不开
		String source = ConfigPropertyEncryptor.describeKeySource();

		assertNotNull(source);
		assertFalse(source.isBlank());
	}

	@Test
	void shouldBeAbleToEncryptRepeatedly() {
		// 静态惰性初始化不应有副作用，多次调用都要正常
		assertDoesNotThrow(() -> {
			for (int i = 0; i < 100; i++) {
				ConfigPropertyEncryptor.maybeDecrypt(ConfigPropertyEncryptor.encrypt("v" + i));
			}
		});
	}
}
