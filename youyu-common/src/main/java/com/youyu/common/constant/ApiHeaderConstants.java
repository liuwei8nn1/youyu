package com.youyu.common.constant;

/**
 * 服务间约定的 HTTP 请求/响应头
 * <p>
 * 统一 {@code YY-} 前缀，便于网关识别、日志脱敏和排查。
 */
public final class ApiHeaderConstants {

    private ApiHeaderConstants() {
    }

    // ==================== 签名相关（客户端携带） ====================

    /** 客户端标识 */
    public static final String APP_ID = "YY-App-Id";

    /** 请求时间戳（毫秒） */
    public static final String TIMESTAMP = "YY-Timestamp";

    /** 一次性随机数 */
    public static final String NONCE = "YY-Nonce";

    /** HMAC-SHA256 签名 */
    public static final String SIGNATURE = "YY-Signature";

    /** 请求体/参数摘要 */
    public static final String DIGEST = "YY-Digest";

    // ==================== 网关注入（内部可信） ====================

    /**
     * 客户端场景（WEB / API）
     * <p>
     * 网关验签通过后按 appId 配置注入；客户端传入的同名头会被覆盖。
     */
    public static final String CLIENT_SCENE = "YY-Client-Scene";

    /**
     * 响应加密密钥（Base64 编码的 32 字节密钥）
     * <p>
     * 网关验签通过后用该 appId 的 secret 派生（sha256(secret + "resp")）后注入，
     * 服务端直接用它加密响应，避免服务配置与客户端 appSecret 不一致导致解密失败。
     * 客户端传入的同名头会被网关覆盖。
     */
    public static final String RESP_KEY = "YY-Resp-Key";

    // ==================== 响应加密 ====================

    /** 响应已加密标记（响应头） */
    public static final String ENCRYPTED = "YY-Encrypted";

    /** 请求触发响应加密（调试/灰度） */
    public static final String ENCRYPT = "YY-Encrypt";
}
