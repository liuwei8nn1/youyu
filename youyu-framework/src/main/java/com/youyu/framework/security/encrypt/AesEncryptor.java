package com.youyu.framework.security.encrypt;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 响应数据 AES-GCM 加密工具
 * <p>
 * 密钥由网关验签后按请求方 appId 的 secret 派生（{@code sha256(secret + "resp")}），
 * 通过内部头 {@code YY-Resp-Key} 注入，服务端不再持有任何密钥配置。
 * 每次加密使用随机 12 字节 IV，密文格式为 {@code Base64(iv[12] + ciphertext + tag[16])}，
 * GCM 自带完整性认证（防密文被篡改）。
 * <p>
 * 必须与前端 {@code decrypt.ts} 保持算法、密钥派生、密文格式完全一致。
 * 纯静态工具类，不依赖 Spring Bean。
 */
public final class AesEncryptor {

	private static final String ALGORITHM = "AES";

	private static final String TRANSFORMATION = "AES/GCM/NoPadding";

	/** GCM 推荐 IV 长度（字节） */
	private static final int IV_LENGTH = 12;

	/** GCM 认证 tag 长度（字节） */
	private static final int TAG_LENGTH_BITS = 128;

	private static final SecureRandom SECURE_RANDOM = new SecureRandom();

	private AesEncryptor() {
	}

	/**
	 * 使用网关注入的 32 字节密钥加密。
	 * <p>
	 * 多 appId 各自 secret 不同也能正确加密：密钥由网关按请求方 appId 派生。
	 */
	public static String encryptWithKey(byte[] key, String plainText) {
		try {
			byte[] iv = new byte[IV_LENGTH];
			SECURE_RANDOM.nextBytes(iv);

			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, ALGORITHM), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

			byte[] result = new byte[IV_LENGTH + cipherText.length];
			System.arraycopy(iv, 0, result, 0, IV_LENGTH);
			System.arraycopy(cipherText, 0, result, IV_LENGTH, cipherText.length);
			return Base64.getEncoder().encodeToString(result);
		} catch (Exception e) {
			throw new IllegalStateException("响应数据加密失败", e);
		}
	}
}
