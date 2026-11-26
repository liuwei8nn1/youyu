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
 * 把前缀密文替换为明文，避免数据库密码、第三方 key、jwt.secret 等明文落入配置中心。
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

	/** 当前生效密钥的来源描述（不含密钥本身），供排查「密文与运行环境密钥不一致」 */
	private static volatile String keySource;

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
					String fromEnv = System.getenv(ENV_KEY);
					String fromProp = System.getProperty(SYS_PROP_KEY);
					String raw;
					if (!isBlank(fromEnv)) {
						raw = fromEnv;
						keySource = "环境变量 " + ENV_KEY;
					} else if (!isBlank(fromProp)) {
						raw = fromProp;
						keySource = "系统属性 " + SYS_PROP_KEY;
					} else {
						raw = DEFAULT_KEY;
						keySource = "本地兜底密钥（仅限开发；生产必须注入 " + ENV_KEY + "）";
					}
					key = new SecretKeySpec(sha256(raw), ALGORITHM);
				}
			}
		}
		return key;
	}

	/**
	 * 当前生效密钥的来源描述（<b>不含密钥本身</b>）。
	 * <p>
	 * 存在的理由：密文只能用「加密时那把密钥」解开，密钥不一致时启动直接失败，
	 * 而报错信息里看不出用的是哪把。生成密文前先看一眼这个值，能避免一整类上线事故 ——
	 * 尤其是本地没设 {@code CONFIG_ENCRYPT_KEY}，就会静默落到兜底密钥，
	 * 生成的密文拿去生产（注入了环境变量）必然解不开。
	 */
	public static String describeKeySource() {
		resolveKey();
		return keySource;
	}

	/**
	 * 命令行生成密文（运维/开发用）。
	 * <p>
	 * 纯 JDK 实现、无外部依赖，可以直接跑 framework 的 jar：
	 * <pre>
	 * java -cp youyu-framework-0.0.1-SNAPSHOT.jar \
	 *      com.youyu.framework.security.config.ConfigPropertyEncryptor '新的数据库密码'
	 * </pre>
	 * 会先打印<b>当前生效的密钥来源</b>，再打印密文。加密与运行环境必须用同一把密钥。
	 * <p>
	 * 反向校验（拿到一段密文，确认当前密钥能不能解开）：
	 * <pre>
	 * java -cp youyu-framework-0.0.1-SNAPSHOT.jar \
	 *      com.youyu.framework.security.config.ConfigPropertyEncryptor -d 'yy-encr:...'
	 * </pre>
	 */
	public static void main(String[] args) {
		if (args.length == 0) {
			System.err.println("用法: java -cp <youyu-framework.jar> "
					+ ConfigPropertyEncryptor.class.getName() + " <明文>");
			System.err.println("      java -cp <youyu-framework.jar> "
					+ ConfigPropertyEncryptor.class.getName() + " -d <密文>   # 反向校验");
			System.err.println("当前密钥来源: " + describeKeySource());
			System.exit(2);
			return;
		}

		// 反向校验：确认某段密文能否被当前密钥解开（排查「密钥不一致」最快的手段）
		if (args.length == 2 && ("-d".equals(args[0]) || "--decrypt".equals(args[0]))) {
			System.out.println("密钥来源 : " + describeKeySource());
			System.out.println("明文     : " + maybeDecrypt(args[1]));
			return;
		}

		// 支持带空格的密码：shell 已按引号合并的会是一个参数，未加引号的用空格拼回
		String plain = String.join(" ", args);
		String cipher = encrypt(plain);
		System.out.println("密钥来源 : " + describeKeySource());
		System.out.println("明文     : " + plain);
		System.out.println("密文     : " + cipher);
		System.out.println();
		System.out.println("把下面整行（含 yy-encr: 前缀）粘到配置里即可：");
		System.out.println(cipher);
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
