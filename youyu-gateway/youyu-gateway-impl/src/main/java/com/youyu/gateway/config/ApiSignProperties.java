package com.youyu.gateway.config;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * API 签名验证配置属性
 * <p>
 * 配置示例：
 * <pre>
 * youyu:/n *   api-sign:
 *   enabled: true
 *   clients:
 *     web-app:
 *       secret: web-secret-key
 *       scene: WEB              # refresh token 只走 HttpOnly Cookie
 *     ios-app:
 *       secret: ios-secret-key
 *       scene: API              # refresh token 走响应体
 *   time-window: 60
 *   require-request-digest: true
 *   nonce-enabled: true
 *   nonce-type: state-changing
 *   nonce-store: redis          # redis（默认，多实例共享）/ local（进程内，仅单实例）
 *   nonce-local-max-size: 200000
 * </pre>
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "youyu.api-sign")
public class ApiSignProperties {

    /** 是否启用签名验证（默认false） */
    private boolean enabled = false;

    /** 客户端配置映射 (AppId -> 客户端信息：密钥 + 场景) */
    private Map<String, Client> clients = new HashMap<>();

    /**
     * 完全跳过验签的路径（精确匹配）。
     * <p>
     * 只用于「浏览器无法附加请求头」的场景：目前是文件下载端点——
     * 它靠 URL 里的签名令牌授权，{@code <img src>} / {@code <a href>} 带不了 {@code YY-*} 头。
     * <p>
     * 注意与「上传豁免摘要」区分：上传（{@code /api/basics/file/put}）走完整验签，
     * 只在 {@code ApiSignatureFilter} 内部豁免 {@code YY-Digest} 一项，不在此列。
     */
    private List<String> skipPaths = new ArrayList<>();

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
     * nonce 存储方式
     * <p>
     * 默认 {@link NonceStoreType#REDIS}：跨网关实例共享，多副本部署下防重放才成立。
     * <p>
     * {@link NonceStoreType#LOCAL} 把 nonce 存在进程内（Caffeine，带 TTL + 容量上限），
     * 省掉每写请求一次 Redis 往返，但<b>只在单实例部署下与 Redis 等价</b>；
     * 多副本时重放成功率约 {@code (N-1)/N}，等于防重放失效。仅用于单实例 / 压测 /
     * Redis 故障应急。
     */
    private NonceStoreType nonceStore = NonceStoreType.REDIS;

    /**
     * 本地 nonce 存储的最大条目数（仅 {@code nonce-store=local} 生效）
     * <p>
     * 防 OOM 的硬上限。常驻条目数 ≈ {@code nonce-ttl-seconds × 写请求 QPS}，
     * 单条约 150–200 字节：20 万条约 30–40 MB。容量打满后 Caffeine 淘汰低频条目，
     * 被淘汰的 nonce 可以被重放（降级方向是漏放，不会误拒正常请求）。
     */
    private int nonceLocalMaxSize = 200_000;

    /**
     * 单个客户端配置
     */
    @Data
    public static class Client {

        /** 签名密钥 */
        private String secret;

        /**
         * 客户端场景
         * <p>
         * WEB：refresh token 只通过 HttpOnly Cookie 下发，响应体不返回；
         * API：refresh token 走响应体，兼容 App / 第三方接入。
         */
        private String scene = "API";
    }

    /**
     * nonce 消费范围
     */
    public enum NonceType {
        /** 所有请求都消费 nonce */
        ALL,
        /** 只对 POST/PUT/PATCH/DELETE 消费 nonce */
        STATE_CHANGING
    }

    /**
     * nonce 存储方式
     */
    public enum NonceStoreType {
        /** Redis（跨实例共享，默认） */
        REDIS,
        /** 进程内 Caffeine（仅单实例部署等价，省 Redis 往返） */
        LOCAL
    }
}
