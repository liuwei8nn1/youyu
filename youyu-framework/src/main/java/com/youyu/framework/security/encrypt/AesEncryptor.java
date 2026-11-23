package com.youyu.framework.security.encrypt;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 响应数据 AES-GCM 加解密工具
 * <p>
 * 采用 AES-256-GCM：密钥由 {@code sha256(secret + salt)} 派生为 32 字节，
 * 每次加密使用随机 12 字节 IV，密文格式为 {@code Base64(iv[12] + ciphertext + tag[16])}，
 * GCM 自带完整性认证（防密文被篡改）。
 * <p>
 * 必须与前端 {@code decrypt.ts} 保持算法、派生、密文格式完全一致。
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
	 * 加密明文为 Base64 密文（含 IV 前缀）
	 */
	public static String encrypt(String plainText, String secret, String salt) {
		try {
			byte[] key = deriveKey(secret, salt);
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

	/**
	 * 解密 Base64 密文（含 IV 前缀）
	 */
	public static String decrypt(String cipherText, String secret, String salt) {
		try {
			byte[] key = deriveKey(secret, salt);
			byte[] data = Base64.getDecoder().decode(cipherText);
			if (data.length < IV_LENGTH) {
				throw new IllegalArgumentException("密文长度非法");
			}
			byte[] iv = new byte[IV_LENGTH];
			System.arraycopy(data, 0, iv, 0, IV_LENGTH);

			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, ALGORITHM), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] plainText = cipher.doFinal(data, IV_LENGTH, data.length - IV_LENGTH);
			return new String(plainText, StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("响应数据解密失败", e);
		}
	}

	/**
	 * 派生密钥：sha256(secret + salt) 取 32 字节作为 AES-256 密钥。
	 * 与签名 HMAC（直接用 secret 作为 key）隔离。
	 */
	private static byte[] deriveKey(String secret, String salt) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			return digest.digest((secret + salt).getBytes(StandardCharsets.UTF_8));
		} catch (Exception e) {
			throw new IllegalStateException("SHA-256 不可用", e);
		}
	}
}
