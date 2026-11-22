package com.youyu.gateway.config;

import java.util.HashMap;
import java.util.Map;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * API 签名验证配置属性
 * <p>
 * 配置示例：
 * <pre>
 * api-sign:
 *   enabled: true
 *   secrets:
 *     web-app: web-secret-key
 *     ios-app: ios-secret-key
 *   time-window: 60
 *   require-request-digest: true
 *   nonce-enabled: true
 *   nonce-type: state-changing
 * </pre>
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "api-sign")
public class ApiSignProperties {

    /** 是否启用签名验证（默认false） */
    private boolean enabled = false;

    /** 签名密钥映射 (AppId -> AppSecret) */
    private Map<String, String> secrets = new HashMap<>();

    /** 时间窗口（秒），请求时间与服务器时间偏差超过此值将拒绝（默认60秒） */
    private long timeWindow = 60;

    /**
     * 是否强制要求携带 YY-Digest 头
     * <p>
     * true（默认）：带 body 的请求未携带 {@code YY-Digest} 直接拒绝；GET / 空 body 请求不受影响；
     * false：摘要头可选，但一旦携带就会纳入签名字符串，被篡改或删除都会导致验签失败。
     */
    private boolean requireRequestDigest = true;

    /**
     * 是否启用 nonce 一次性消费（Redis SETNX）
     * <p>
     * 开启后同一 nonce 只能使用一次，配合时间窗才能挡住窗口内的重放攻击。
     */
    private boolean nonceEnabled = true;

    /**
     * nonce 消费范围
     * <p>
     * 默认 {@link NonceType#STATE_CHANGING}：只对 POST/PUT/PATCH/DELETE 消费 nonce，
     * GET/HEAD/OPTIONS 等只读请求跳过 Redis，降低高并发下的 Redis 压力；
     * {@link NonceType#ALL}：所有请求都消费 nonce，适合对重放极其敏感的接口。
     */
    private NonceType nonceType = NonceType.STATE_CHANGING;

    /**
     * nonce 保留时长（秒），必须大于等于时间窗口，建议为窗口的 2 倍以覆盖多实例时钟偏差
     */
    private long nonceTtlSeconds = 120;

    /**
     * nonce 消费范围
     */
    public enum NonceType {
        /** 所有请求都消费 nonce */
        ALL,
        /** 只对 POST/PUT/PATCH/DELETE 消费 nonce */
        STATE_CHANGING
    }
}
