package com.youyu.common.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;

/**
 * HKDF-SHA256 密钥派生（RFC 5869）
 * <p>
 * 只用一把主密钥，按 {@code info} 为每个字段派生独立的 32 字节子密钥：
 * 某个字段的密钥泄露不会波及其他字段，也不需要为每个字段单独配置密钥。
 * <p>
 * 当前仅支持输出 32 字节（AES-256 所需长度），够用且避免多轮 Expand 的实现复杂度。
 */
public final class Hkdf {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private static final int HASH_LENGTH = 32;

    private Hkdf() {
    }

    /**
     * 派生密钥
     *
     * @param ikm    主密钥材料
     * @param info   上下文（不同 info 派生出不同密钥）
     * @param length 输出长度，仅支持 32
     */
    public static byte[] deriveKey(byte[] ikm, String info, int length) {
        if (length != HASH_LENGTH) {
            throw new IllegalArgumentException("HKDF 输出长度仅支持 " + HASH_LENGTH + " 字节");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            // Extract：salt 为空时按 RFC 使用全 0
            mac.init(new SecretKeySpec(new byte[HASH_LENGTH], HMAC_SHA256));
            byte[] prk = mac.doFinal(ikm);

            // Expand：T(1) = HMAC(PRK, info || 0x01)
            mac.init(new SecretKeySpec(prk, HMAC_SHA256));
            mac.update(info.getBytes(StandardCharsets.UTF_8));
            mac.update((byte) 0x01);
            byte[] okm = mac.doFinal();
            return Arrays.copyOf(okm, length);
        } catch (GeneralSecurityException e) {
            throw new CryptoException("HKDF 密钥派生失败", e);
        }
    }
}
