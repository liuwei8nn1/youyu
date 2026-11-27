package com.youyu.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * 响应加密密钥派生
 * <p>
 * AES 密钥 = {@code sha256(appSecret + "resp")}，与签名 HMAC（直接使用 appSecret）隔离。
 * <p>
 * 网关验签后用请求方 appId 对应的 secret 派生，并通过内部头 {@code YY-Resp-Key} 传给下游，
 * 下游不再依赖本地配置的 secret；前端用自己构建时的 appSecret 派生同一把密钥解密。
 * 这样多 appId 各自使用不同 secret 时也能正确解密。
 */
public final class ResponseKeyDeriver {

    /** 派生盐，必须与前端 {@code decrypt.ts} 的 SALT 保持一致 */
    public static final String SALT = "resp";

    private ResponseKeyDeriver() {
    }

    /**
     * 派生 AES-256 密钥（32 字节）
     */
    public static byte[] derive(String secret) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest((secret + SALT).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
