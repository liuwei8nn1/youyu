package com.youyu.framework.security.config;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Key;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 配置中心敏感配置加解密工具
 * <p>
 * 约定：敏感配置值以 {@value #PREFIX} 前缀开头，如 {@code yy-encr:...}。
 * 启动时由 {@link ConfigDecryptSupport} 遍历 environment 的 PropertySource，
 * 将前缀密文原地替换为明文，避免数据库密码、第三方 key、jwt.secret 等明文落入配置中心。
 * <p>
 * 密钥来源（优先级从高到低）：
 * <ol>
 *   <li>环境变量 {@code CONFIG_ENCRYPT_KEY}</li>
 *   <li>系统属性 {@code config.encrypt.key}</li>
 *   <li>本地默认兜底密钥（仅供开发，生产必须通过前两者注入）</li>
 * </ol>
 * <p>
 * 采用 AES-256-GCM：密钥由上述来源经 SHA-256 派生为 32 字节，
 * 每次加密使用随机 12 字节 IV，密文格式为 {@code Base64(iv[12] + ciphertext + tag[16])}，
 * GCM 自带完整性认证，可检测密文被篡改。
 * <p>
 * 纯静态工具类，不依赖 Spring Bean，可在 Environment 阶段安全调用。
 */
public final class ConfigPropertyEncryptor {

	/** 密文前缀标识 */
	public static final String PREFIX = "yy-encr:";

	/** 密钥环境变量名 */
	private static final String ENV_KEY = "CONFIG_ENCRYPT_KEY";

	/** 密钥系统属性名 */
	private static final String SYS_PROP_KEY = "config.encrypt.key";

	/** 本地开发兜底密钥（生产环境必须通过环境变量/系统属性覆盖） */
	private static final String DEFAULT_KEY = "youyu-local-dev-key";

	private static final String ALGORITHM = "AES";

	private static final String TRANSFORMATION = "AES/GCM/NoPadding";

	/** GCM 推荐 IV 长度（字节） */
	private static final int IV_LENGTH = 12;

	/** GCM 认证 tag 长度（bit） */
	private static final int TAG_LENGTH_BITS = 128;

	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	/** 密钥惰性初始化：首次调用时解析，避免静态块早于环境变量注入 */
	private static volatile Key key;

	private ConfigPropertyEncryptor() {
	}

	/** 将明文加密为带 {@value #PREFIX} 前缀的密文（供运维/开发生成密文用） */
	public static String encrypt(String plainText) {
		try {
			byte[] iv = new byte[IV_LENGTH];
			SECURE_RANDOM.nextBytes(iv);

			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.ENCRYPT_MODE, resolveKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

			byte[] result = new byte[IV_LENGTH + cipherText.length];
			System.arraycopy(iv, 0, result, 0, IV_LENGTH);
			System.arraycopy(cipherText, 0, result, IV_LENGTH, cipherText.length);
			return PREFIX + Base64.getEncoder().encodeToString(result);
		} catch (Exception e) {
			throw new IllegalStateException("配置加密失败", e);
		}
	}

	/** 解密去掉 {@value #PREFIX} 前缀后的密文 */
	public static String decrypt(String cipherText) {
		try {
			byte[] data = Base64.getDecoder().decode(cipherText);
			if (data.length < IV_LENGTH) {
				throw new IllegalArgumentException("密文长度非法");
			}
			byte[] iv = new byte[IV_LENGTH];
			System.arraycopy(data, 0, iv, 0, IV_LENGTH);

			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.DECRYPT_MODE, resolveKey(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] plainText = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
			return new String(plainText, StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("配置解密失败", e);
		}
	}

	/** 若值以 {@value #PREFIX} 开头则解密，否则原样返回 */
	public static String maybeDecrypt(String value) {
		if (isEncrypted(value)) {
			return decrypt(value.substring(PREFIX.length()));
		}
		return value;
	}

	public static boolean isEncrypted(String value) {
		return value != null && value.startsWith(PREFIX);
	}

	/**
	 * 解析密钥：环境变量 → 系统属性 → 本地兜底。
	 * <p>
	 * 任意长度的密钥字符串经 SHA-256 派生为 32 字节，作为 AES-256 密钥。
	 */
	private static Key resolveKey() {
		if (key == null) {
			synchronized (ConfigPropertyEncryptor.class) {
				if (key == null) {
					String raw = System.getenv(ENV_KEY);
					if (isBlank(raw)) {
						raw = System.getProperty(SYS_PROP_KEY);
					}
					if (isBlank(raw)) {
						raw = DEFAULT_KEY;
					}
					key = new SecretKeySpec(sha256(raw), ALGORITHM);
				}
			}
		}
		return key;
	}

	private static byte[] sha256(String raw) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			throw new IllegalStateException("SHA-256 不可用", e);
		}
	}

	private static boolean isBlank(String s) {
		return s == null || s.trim().isEmpty();
	}
}
