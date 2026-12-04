package com.youyu.gateway.nonce;

import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.gateway.config.ApiSignProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Redis 实现的 nonce 存储（默认）。
 * <p>
 * 用 {@code SET NX PX}（{@code setIfAbsent + TTL}）做原子消费：置位成功即「首次使用」，
 * 置位失败即「已使用」。命令本身是原子的，不需要额外的锁。
 * <p>
 * <b>为什么默认是这个</b>：网关一旦多副本部署，只有共享存储才能让「同一个 nonce」
 * 在所有实例上同时失效。本地存储在多副本下等于把防重放拆成 N 份独立的、各自为政的记录，
 * 攻击者重放 N 次就必然有一次落到没见过的实例上。
 * <p>
 * <b>降级策略</b>（Redis 不可用 / 未配置时）：
 * <ul>
 *   <li>状态变更请求（POST/PUT/PATCH/DELETE）<b>fail-closed</b>：宁可短暂阻断写操作，
 *       也不能在故障期间留下重放窗口 —— 写操作被重放后果不可逆（重复下单、重复扣款）；</li>
 *   <li>只读请求（仅 {@code nonce-type=all} 时会走到这里）<b>fail-open</b>：读没有副作用，
 *       不值得为一个辅助性的去重把读流量也打死。</li>
 * </ul>
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "youyu.api-sign", name = "nonce-store", havingValue = "redis", matchIfMissing = true)
public class RedisNonceStore implements NonceStore {

    private final ApiSignProperties apiSignProperties;
    private final ObjectProvider<ReactiveStringRedisTemplate> redisTemplateProvider;

    public RedisNonceStore(ApiSignProperties apiSignProperties,
                           ObjectProvider<ReactiveStringRedisTemplate> redisTemplateProvider) {
        this.apiSignProperties = apiSignProperties;
        this.redisTemplateProvider = redisTemplateProvider;
    }

    @Override
    public Mono<NonceResult> consume(String appId, String nonce, HttpMethod method) {
        ReactiveStringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        if (redisTemplate == null) {
            return Mono.just(degradeOnStorageUnavailable(method, appId, nonce, null));
        }
        String key = RedisKeys.calcSignNonceKey(appId, nonce);
        return redisTemplate.opsForValue()
                .setIfAbsent(key, "1", Duration.ofSeconds(apiSignProperties.getNonceTtlSeconds()))
                .map(acquired -> acquired ? NonceResult.OK : NonceResult.DUPLICATE)
                .onErrorResume(e -> Mono.just(degradeOnStorageUnavailable(method, appId, nonce, e)));
    }

    /**
     * 存储不可用时的降级决策：状态变更请求 fail-closed，只读请求 fail-open。
     * <p>
     * {@code nonce-type=all} 时 GET/HEAD 也会被纳入 nonce，此时存储故障不应阻断读流量；
     * 其余（{@code state-changing} 下的写方法）一律 fail-closed。
     */
    private NonceResult degradeOnStorageUnavailable(HttpMethod method, String appId, String nonce, Throwable cause) {
        boolean readOnly = HttpMethod.GET.equals(method) || HttpMethod.HEAD.equals(method)
                || HttpMethod.OPTIONS.equals(method) || HttpMethod.TRACE.equals(method);
        if (readOnly) {
            log.warn("Nonce 存储不可用，只读请求降级放行: appId={}, nonce={}", appId, nonce, cause);
            return NonceResult.OK;
        }
        log.error("Nonce 存储不可用，状态变更请求 fail-closed: appId={}, nonce={}", appId, nonce, cause);
        return NonceResult.UNAVAILABLE;
    }
}
