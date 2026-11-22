package com.youyu.framework.security.digest;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * 请求摘要工具（YY-Digest）
 * <p>
 * 统一使用 {@code YY-Digest} 头，按请求类型选择算法标识：
 * <pre>
 * 原始 body（JSON 等）：YY-Digest: sha-256=:BASE64编码的32字节:
 * 表单（form-urlencoded）：YY-Digest: sha-256-form=:BASE64编码的32字节:
 * </pre>
 * 摘要只做完整性校验，不参与身份认证；真正的防篡改能力来自网关对签名字符串的 HMAC 校验。
 * <p>
 * 与 MD5 的取舍：SHA-256 在现代 CPU（x86 SHA-NI / ARMv8 crypto）上吞吐高于 MD5，
 * 且 SHA-256 是通用完整性校验的标准选择，MD5 已不适合防篡改场景。
 */
public final class RequestDigest {

    /** 原始 body 的算法标识 */
    public static final String ALGORITHM = "sha-256";

    /** 单次计算允许的最大摘要头长度，防止畸形头导致的解析开销 */
    private static final int MAX_HEADER_LENGTH = 256;

    /**
     * MessageDigest 非线程安全，按线程复用避免每次请求都做 provider 查找。
     * 虚拟线程下每个线程各持一份，成本可忽略。
     */
    private static final ThreadLocal<MessageDigest> SHA256 = ThreadLocal.withInitial(() -> {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
    });

    private RequestDigest() {
    }

    /**
     * 计算原始请求体的摘要头值
     *
     * @param body 原始请求体字节
     * @return 形如 {@code sha-256=:xxxx:}
     */
    public static String compute(byte[] body) {
        return compute(ALGORITHM, body);
    }

    /**
     * 按指定算法标识计算摘要头值
     *
     * @param algorithm 算法标识，例如 {@code sha-256} / {@code sha-256-form}
     * @param body      参与摘要的字节
     * @return 形如 {@code algorithm=:BASE64:}
     */
    public static String compute(String algorithm, byte[] body) {
        byte[] hash = SHA256.get().digest(body == null ? new byte[0] : body);
        return algorithm + "=:" + Base64.getEncoder().encodeToString(hash) + ":";
    }

    /**
     * 校验原始请求体与摘要头是否一致（只认 {@code sha-256}）
     */
    public static boolean matches(String headerValue, byte[] body) {
        return matches(ALGORITHM, headerValue, body);
    }

    /**
     * 按指定算法标识校验摘要头
     * <p>
     * 支持单个或多个摘要（逗号分隔），只取与 algorithm 完全匹配的那一段；
     * 比较使用常量时间比较，避免时序侧信道。
     *
     * @param algorithm   期望的算法标识
     * @param headerValue Header 原始值
     * @param body        参与摘要的字节
     * @return true=一致
     */
    public static boolean matches(String algorithm, String headerValue, byte[] body) {
        byte[] declared = decode(algorithm, headerValue);
        if (declared == null) {
            return false;
        }
        byte[] actual = SHA256.get().digest(body == null ? new byte[0] : body);
        return MessageDigest.isEqual(declared, actual);
    }

    /**
     * 从 Header 值中解析指定算法的摘要
     *
     * @return 解析失败返回 null
     */
    private static byte[] decode(String algorithm, String headerValue) {
        if (algorithm == null || algorithm.isBlank()
                || headerValue == null || headerValue.isBlank() || headerValue.length() > MAX_HEADER_LENGTH) {
            return null;
        }
        // 允许同时携带多个算法摘要，用逗号分隔
        for (String part : headerValue.split(",")) {
            String token = part.trim();
            if (token.regionMatches(true, 0, algorithm + "=", 0, algorithm.length() + 1)) {
                String value = token.substring(algorithm.length() + 1).trim();
                // 兼容 RFC 9530 的:包裹写法，也兼容不带冒号的旧写法
                if (value.length() >= 2 && value.startsWith(":") && value.endsWith(":")) {
                    value = value.substring(1, value.length() - 1);
                }
                return decodeBase64(value);
            }
        }
        return null;
    }

    private static byte[] decodeBase64(String value) {
        String padded = value;
        switch (value.length() % 4) {
            case 2 -> padded = value + "==";
            case 3 -> padded = value + "=";
            default -> {
                // 无需补位
            }
        }
        try {
            return Base64.getDecoder().decode(padded);
        } catch (IllegalArgumentException e) {
            try {
                return Base64.getUrlDecoder().decode(padded);
            } catch (IllegalArgumentException ex) {
                return null;
            }
        }
    }
}
