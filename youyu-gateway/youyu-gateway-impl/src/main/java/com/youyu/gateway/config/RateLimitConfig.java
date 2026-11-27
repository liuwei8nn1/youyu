package com.youyu.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

/**
 * 限流键解析：按客户端 IP。
 * <p>
 * 供路由上的 {@code RequestRateLimiter} 使用（当前挂在文件下载与短链跳转两条公开路径上）。
 * 这两条路径都是<b>匿名可访问</b>的：令牌/短码泄露后可以被无限次请求打满带宽与磁盘 IO，
 * 加一层按 IP 的速率闸门是成本最低的兜底。
 * <p>
 * 取值优先用 {@code X-Forwarded-For} 的<b>最后一段</b>：
 * <ul>
 *   <li>取第一段会被客户端伪造（自己发一个 {@code X-Forwarded-For: 1.2.3.4}，代理再追加真实 IP）；</li>
 *   <li>最后一段是最近一跳代理追加的，也就是它看到的真实来源，伪造不进去。</li>
 * </ul>
 * 没有代理头时退回 TCP 连接的对端地址。
 */
@Configuration
public class RateLimitConfig {

    /** 限流键的 bean 名，yml 里以 {@code "#{@ipKeyResolver}"} 引用 */
    public static final String IP_KEY_RESOLVER = "ipKeyResolver";

    /**
     * 路由通过 bean 名 {@code #{@ipKeyResolver}} 显式引用。
     * <p>
     * 标 {@code @Primary} 是因为 {@code RequestRateLimiterGatewayFilterFactory}
     * 要求容器里只有单个 {@code KeyResolver} 可注入；当前存在 {@code smartKeyResolver}
     * 和本 bean 两个实现，必须指定默认候选，否则网关启动失败。
     */
    @Bean(IP_KEY_RESOLVER)
    @Primary
    public KeyResolver ipKeyResolver() {
        return exchange -> Mono.just(resolveClientIp(exchange.getRequest()));
    }

    private static String resolveClientIp(ServerHttpRequest request) {
        String forwarded = request.getHeaders().getFirst("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            String[] hops = forwarded.split(",");
            for (int i = hops.length - 1; i >= 0; i--) {
                String hop = hops[i].trim();
                if (!hop.isEmpty()) {
                    return hop;
                }
            }
        }
        InetSocketAddress remote = request.getRemoteAddress();
        if (remote == null) {
            return "unknown";
        }
        return remote.getAddress() == null ? remote.getHostString() : remote.getAddress().getHostAddress();
    }
}
