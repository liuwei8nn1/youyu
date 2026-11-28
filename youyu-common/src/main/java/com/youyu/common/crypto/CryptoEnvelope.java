package com.youyu.common.crypto;

import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 字段密文信封格式
 * <p>
 * 密文形如 {@code yy-v1:Base64(nonce[12] + ciphertext + tag[16])}：
 * <ul>
 *   <li>{@code yy-v1:} 随机 IV，同一明文每次密文不同；</li>
 *   <li>{@code yy-v1d:} 确定性加密，同一明文密文固定，用于等值查询 / 唯一索引；</li>
 *   <li>版本号 {@code v1} 便于将来无痛升级算法，{@code d} 标记确定性模式。</li>
 * </ul>
 * 格式严格匹配且 Base64 解码后长度足够才算密文，否则按「明文」处理
 * （运维手工写入的明文不应被当作密文解密而报错）。
 */
public final class CryptoEnvelope {

    /** 随机 IV 密文前缀 */
    public static final String PREFIX_RANDOM = "yy-v1:";

    /** 确定性加密密文前缀 */
    public static final String PREFIX_DETERMINISTIC = "yy-v1d:";

    /** 当前实现支持的密文版本 */
    public static final int CURRENT_VERSION = 1;

    /** 12 字节 IV + 16 字节 GCM tag，低于该长度不可能是合法密文 */
    static final int MIN_PAYLOAD_BYTES = 28;

    private static final Pattern ENVELOPE = Pattern.compile("^yy-v([0-9]{1,3})(d?):([A-Za-z0-9+/]+={0,2})$");

    private CryptoEnvelope() {
    }

    /**
     * 按模式返回密文前缀
     */
    public static String prefix(boolean deterministic) {
        return deterministic ? PREFIX_DETERMINISTIC : PREFIX_RANDOM;
    }

    /**
     * 判断字符串是否为合法密文信封
     * <p>
     * 必须同时满足：前缀格式正确 + Base64 可解码 + 解码长度足够。
     * 任一条件不满足都按明文处理，避免误伤人工维护的数据。
     */
    public static boolean isEnvelope(String value) {
        // 快速否定：绝大多数业务字段不是密文，先做廉价前缀判断再走正则 + Base64
        if (value == null || !value.startsWith("yy-v")) {
            return false;
        }
        Matcher matcher = match(value);
        if (matcher == null) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(matcher.group(3)).length >= MIN_PAYLOAD_BYTES;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * 匹配密文信封，不匹配返回 null
     */
    static Matcher match(String value) {
        if (value == null) {
            return null;
        }
        Matcher matcher = ENVELOPE.matcher(value);
        return matcher.matches() ? matcher : null;
    }
}
