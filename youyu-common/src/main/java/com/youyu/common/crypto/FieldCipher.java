package com.youyu.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.regex.Matcher;

/**
 * 字段加密器（AES-256-GCM）
 * <p>
 * 一个实例持有一把主密钥，按字段上下文派生独立子密钥并缓存：
 * <ul>
 *   <li>加密密钥 = {@code HKDF(master, context)}；</li>
 *   <li>确定性 nonce = {@code HMAC-SHA256(HKDF(master, context + ":nonce"), plaintext)} 的前 12 字节。</li>
 * </ul>
 * 随机模式每次生成 12 字节随机 nonce；两种模式的密文都自带 nonce 与 GCM tag，
 * 解密时只需字段上下文，与写入时使用的模式无关。
 * <p>
 * 无 Spring 依赖，可被框架层、跑批工具直接复用。
 */
public final class FieldCipher {

    private static final String ALGORITHM = "AES";

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private static final String HMAC_SHA256 = "HmacSHA256";

    /** GCM 推荐 nonce 长度（字节） */
    private static final int NONCE_LENGTH = 12;

    /** GCM 认证 tag 长度（bit） */
    private static final int TAG_LENGTH_BITS = 128;

    /** 派生密钥长度（AES-256） */
    private static final int KEY_LENGTH = 32;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * HMAC 实例复用：确定性 nonce 计算无 nonce 重用问题，可安全复用。
     * <p>
     * Cipher 不复用：GCM 会拒绝在同一实例上重复用同一 IV（"Cannot reuse iv"），
     * 而确定性加密同一明文会得到相同 IV，因此每次加解密都新建 Cipher 实例。
     */
    private static final ThreadLocal<Mac> HMAC = ThreadLocal.withInitial(FieldCipher::newHmac);

    private final byte[] masterKey;

    /** context -> 加密子密钥 */
    private final ConcurrentMap<String, byte[]> dataKeyCache = new ConcurrentHashMap<>();

    /** context -> 确定性 nonce 子密钥 */
    private final ConcurrentMap<String, byte[]> nonceKeyCache = new ConcurrentHashMap<>();

    public FieldCipher(byte[] masterKey) {
        if (masterKey == null || masterKey.length < 16) {
            throw new IllegalArgumentException("主密钥长度至少 16 字节");
        }
        this.masterKey = masterKey.clone();
    }

    /**
     * 加密
     *
     * @param plaintext     明文
     * @param context       字段上下文
     * @param deterministic 是否确定性加密
     */
    public String encrypt(String plaintext, String context, boolean deterministic) {
        byte[] nonce = deterministic ? deterministicNonce(plaintext, context) : randomNonce();
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(dataKey(context), ALGORITHM),
                    new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return CryptoEnvelope.prefix(deterministic) + Base64.getEncoder().encodeToString(concat(nonce, encrypted));
        } catch (GeneralSecurityException e) {
            throw new CryptoException("字段加密失败: context=" + context, e);
        }
    }

    /**
     * 解密
     * <p>
     * 入参必须已是合法密文信封（调用方先用 {@link CryptoEnvelope#isEnvelope} 判断），
     * 失败抛 {@link CryptoException}，不返回原文。
     *
     * @param envelope 密文
     * @param context  字段上下文
     */
    public String decrypt(String envelope, String context) {
        Matcher matcher = CryptoEnvelope.match(envelope);
        if (matcher == null) {
            throw new CryptoException("密文格式不正确: context=" + context);
        }
        int version = Integer.parseInt(matcher.group(1));
        if (version != CryptoEnvelope.CURRENT_VERSION) {
            throw new CryptoException("不支持的密文版本 v" + version + ": context=" + context);
        }
        byte[] payload;
        try {
            payload = Base64.getDecoder().decode(matcher.group(3));
        } catch (IllegalArgumentException e) {
            throw new CryptoException("密文 Base64 解码失败: context=" + context, e);
        }
        if (payload.length < CryptoEnvelope.MIN_PAYLOAD_BYTES) {
            throw new CryptoException("密文长度不足: context=" + context);
        }
        byte[] nonce = Arrays.copyOfRange(payload, 0, NONCE_LENGTH);
        byte[] encrypted = Arrays.copyOfRange(payload, NONCE_LENGTH, payload.length);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(dataKey(context), ALGORITHM),
                    new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new CryptoException("字段解密失败（密钥不匹配或密文被篡改）: context=" + context, e);
        }
    }

    private byte[] dataKey(String context) {
        return dataKeyCache.computeIfAbsent(context, key -> Hkdf.deriveKey(masterKey, key, KEY_LENGTH));
    }

    private byte[] randomNonce() {
        byte[] nonce = new byte[NONCE_LENGTH];
        SECURE_RANDOM.nextBytes(nonce);
        return nonce;
    }

    private byte[] deterministicNonce(String plaintext, String context) {
        byte[] nonceKey = nonceKeyCache.computeIfAbsent(context,
                key -> Hkdf.deriveKey(masterKey, key + ":nonce", KEY_LENGTH));
        try {
            Mac mac = HMAC.get();
            mac.init(new SecretKeySpec(nonceKey, HMAC_SHA256));
            return Arrays.copyOf(mac.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)), NONCE_LENGTH);
        } catch (GeneralSecurityException e) {
            throw new CryptoException("确定性 nonce 计算失败: context=" + context, e);
        }
    }

    private static Mac newHmac() {
        try {
            return Mac.getInstance(HMAC_SHA256);
        } catch (GeneralSecurityException e) {
            throw new CryptoException("HmacSHA256 不可用", e);
        }
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = new byte[first.length + second.length];
        System.arraycopy(first, 0, result, 0, first.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }
}
