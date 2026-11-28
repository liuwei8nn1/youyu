package com.youyu.framework.security.encrypt.field;

import com.youyu.common.crypto.CryptoEnvelope;
import com.youyu.common.crypto.FieldCipher;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * 字段加解密服务
 * <p>
 * 对业务层屏蔽「开关、空值、已是密文」等判空逻辑：
 * <ul>
 *   <li>未开启（{@code youyu.crypto.enabled=false}）：所有方法原样返回，不影响存量逻辑；</li>
 *   <li>null / 空串：不加密，库中保持原样；</li>
 *   <li>已经是 {@code yy-v1:} / {@code yy-v1d:} 信封的值：不重复加密；</li>
 *   <li>解密时非密文按明文返回（兼容人工维护的存量数据）。</li>
 * </ul>
 */
public class FieldCryptoService {

    private static final String BASE64_PREFIX = "base64:";

    private final boolean enabled;

    /** 未开启时为 null */
    private final FieldCipher cipher;

    public FieldCryptoService(boolean enabled, String masterKey) {
        this.enabled = enabled;
        if (!enabled) {
            this.cipher = null;
            return;
        }
        if (masterKey == null || masterKey.isBlank()) {
            throw new IllegalStateException(
                    "youyu.crypto.enabled=true 时必须配置 youyu.crypto.master-key（生产环境请通过环境变量注入）");
        }
        this.cipher = new FieldCipher(resolveMasterKey(masterKey));
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 是否为合法密文信封
     */
    public boolean isEncrypted(String value) {
        return CryptoEnvelope.isEnvelope(value);
    }

    /**
     * 加密（写入前调用）
     */
    public String encrypt(String plaintext, String context, boolean deterministic) {
        if (!enabled || plaintext == null || plaintext.isEmpty() || CryptoEnvelope.isEnvelope(plaintext)) {
            return plaintext;
        }
        return cipher.encrypt(plaintext, context, deterministic);
    }

    /**
     * 解密（读取后调用），非密文原样返回
     */
    public String decrypt(String value, String context) {
        if (!enabled || value == null || value.isEmpty() || !CryptoEnvelope.isEnvelope(value)) {
            return value;
        }
        return cipher.decrypt(value, context);
    }

    /**
     * 等值查询入参加密
     * <p>
     * 确定性字段（{@code deterministic=true}）查询时必须先走本方法，
     * 上下文与注解上的 {@link com.youyu.common.crypto.EncryptedField#context()} 保持一致。
     */
    public String encryptForQuery(String plaintext, String context, boolean deterministic) {
        return encrypt(plaintext, context, deterministic);
    }

    /**
     * 解析主密钥：{@code base64:} 前缀按 Base64 解码，其余按口令做 SHA-256
     */
    static byte[] resolveMasterKey(String raw) {
        String value = raw.trim();
        if (value.startsWith(BASE64_PREFIX)) {
            byte[] decoded;
            try {
                decoded = Base64.getDecoder().decode(value.substring(BASE64_PREFIX.length()).trim());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("youyu.crypto.master-key 的 Base64 内容非法", e);
            }
            if (decoded.length < 16) {
                throw new IllegalStateException("youyu.crypto.master-key Base64 解码后至少需要 16 字节");
            }
            return decoded;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
