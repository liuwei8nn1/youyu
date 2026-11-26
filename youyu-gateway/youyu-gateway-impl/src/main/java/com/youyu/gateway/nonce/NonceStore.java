package com.youyu.gateway.nonce;

import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

/**
 * nonce 一次性消费存储。
 * <p>
 * 语义只有一条：<b>同一个 {@code (appId, nonce)} 在 TTL 内只能成功一次</b>。
 * 配合 {@code YY-Timestamp} 的时间窗，才是完整的防重放：
 * 时间窗挡住「过期请求」，nonce 挡住「窗口内原样重发」。
 * <p>
 * 两种实现的差别只在「共享范围」，不在「语义」：
 * <ul>
 *   <li>{@link RedisNonceStore}：跨网关实例共享，多副本部署下仍然成立；</li>
 *   <li>{@link LocalNonceStore}：仅进程内，多副本部署下<b>只对「落到同一实例的重放」有效</b>。</li>
 * </ul>
 *
 * @see com.youyu.gateway.config.ApiSignProperties.NonceStoreType
 */
public interface NonceStore {

    /**
     * 消费一个 nonce。
     * <p>
     * 调用方必须已经完成验签：先验签再消费，避免未授权请求白白占用存储。
     *
     * @param appId  应用标识（参与隔离，避免不同应用抄到同一个 nonce 互相干扰）
     * @param nonce  一次性随机串
     * @param method 请求方法，仅用于存储不可用时的降级决策
     *               （状态变更 fail-closed，只读 fail-open）
     * @return {@link NonceResult#OK} 才允许继续
     */
    Mono<NonceResult> consume(String appId, String nonce, HttpMethod method);
}
