package com.youyu.gateway.nonce;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.gateway.config.ApiSignProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * 进程内 nonce 存储（本地模式，<b>只适合单实例部署</b>）。
 * <p>
 * <b>能力边界必须说清楚</b>：nonce 的唯一性只在<b>本进程</b>内成立。网关有 N 个副本时，
 * 攻击者抓一个合法请求在 60 秒窗口内重放，落到原实例被拒、落到其余 N-1 个实例都会被放行，
 * 重放成功率约 {@code (N-1)/N} —— 也就是<b>重放防护基本失效</b>。
 * 这不是「偶尔误判」，而是<b>漏放</b>（false negative），方向与直觉相反：
 * 本地模式不会误拒正常请求，只会放任重放。
 * <p>
 * 因此只在以下场景使用：
 * <ul>
 *   <li>单实例部署（开发、测试、小流量单机）；</li>
 *   <li>压测 / 基准测试：排除 Redis 往返，观察签名环节本身的上限；</li>
 *   <li>Redis 抖动期间的应急开关 —— 本地模式不依赖 Redis，写请求不会 fail-closed。</li>
 * </ul>
 *
 * <h3>内存</h3>
 * 常驻条目数 ≈ {@code TTL × 写请求 QPS}（只有写请求会消费 nonce，
 * {@code nonce-type=state-changing} 时 GET 全免）。单条约 150–200 字节
 * （Caffeine 节点 + 32 字符 key 的 String）。参考：
 * <pre>
 * 写 QPS   60s 条目      内存
 *   100      6 千        ~1 MB
 *  1000      6 万        ~10 MB
 *  5000     30 万        ~50 MB
 * </pre>
 * 所以用 {@code maximumSize} 兜底防 OOM。容量打满后 Caffeine 按 W-TinyLFU 淘汰低频条目，
 * 被淘汰的 nonce 等于「忘记」，可以被重放 —— 这是<b>容量不足时的降级</b>，方向仍是漏放而非误拒。
 *
 * <h3>TTL</h3>
 * 取 {@code nonce-ttl-seconds}（默认 120，即 2 × 时间窗），与 Redis 模式保持一致，
 * 避免切模式时行为悄悄变化。技术上 <b>{@code time-window} 就够</b>：
 * 时间戳一旦超出窗口，请求在时间窗校验那一步就被拒了，nonce 记不记都已无意义。
 * 想省内存就把 {@code nonce-ttl-seconds} 调到等于 {@code time-window}。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "youyu.api-sign", name = "nonce-store", havingValue = "local")
public class LocalNonceStore implements NonceStore {

    private final Cache<String, Boolean> nonces;

    public LocalNonceStore(ApiSignProperties apiSignProperties) {
        long ttlSeconds = Math.max(1, apiSignProperties.getNonceTtlSeconds());
        int maxSize = Math.max(1, apiSignProperties.getNonceLocalMaxSize());
        this.nonces = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(ttlSeconds))
                .maximumSize(maxSize)
                .build();
        if (!apiSignProperties.isNonceEnabled()) {
            log.info("youyu.api-sign.nonce-enabled=false，本地 nonce 存储已创建但不会被使用");
            return;
        }
        log.warn("nonce 使用本地存储（ttl={}s, max={}）：多实例部署下无法跨实例防重放，"
                + "仅限单实例或压测场景，生产多副本请使用 nonce-store=redis", ttlSeconds, maxSize);
    }

    @Override
    public Mono<NonceResult> consume(String appId, String nonce, HttpMethod method) {
        // asMap().putIfAbsent 是原子的：返回 null 表示此前不存在（首次使用）
        boolean firstUse = nonces.asMap().putIfAbsent(appId + ':' + nonce, Boolean.TRUE) == null;
        return Mono.just(firstUse ? NonceResult.OK : NonceResult.DUPLICATE);
    }
}
