package com.youyu.gateway.filter;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 全局安全响应头。
 * <p>
 * 这几项本来是 nginx / CDN 该干的活，但「谁负责」往往在项目里没人认领，
 * 结果是每个接口各写一半（此前只有文件下载端点单独加过 {@code nosniff}）。
 * 统一在网关末尾注入，下游服务不必重复声明。
 * <p>
 * <b>为什么是这几个</b>：
 * <ul>
 *   <li>{@code X-Content-Type-Options: nosniff} —— 禁止浏览器猜 MIME。没有它，
 *       一个被改了扩展名的 html/svg 就可能被当成页面渲染，是 XSS 的经典入口；</li>
 *   <li>{@code X-Frame-Options: SAMEORIGIN} —— 防点击劫持（把接口页面嵌进第三方 iframe
 *       诱导用户点）。用 SAMEORIGIN 而不是 DENY：网关还负责聚合 knife4j 文档，
 *       同源 iframe 需要放行；</li>
 *   <li>{@code Referrer-Policy: no-referrer} —— 跨域跳转不携带 Referer。
 *       带令牌的下载地址就在 URL 里，Referer 一旦外泄等于把令牌送给第三方；</li>
 *   <li>{@code Strict-Transport-Security} —— 只在 HTTPS 请求上设置。HTTP 下浏览器会忽略，
 *       但写死会让"本地 http 调试 → 域名被浏览器记住强制 https"这种坑更容易踩。</li>
 * </ul>
 * <p>
 * <b>刻意没加 {@code Content-Security-Policy}</b>：CSP 必须和具体页面（允许哪些脚本源）绑死，
 * 网关统一给一个值要么没用要么把 knife4j 之类的页面打死。该项应在承载页面的 web 服务上配置，
 * 见 {@code docs/规范/安全规范.md}「上线前必做」。
 */
@Component
public class SecurityHeadersFilter implements GlobalFilter, Ordered {

    private static final String HEADER_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    private static final String HEADER_FRAME_OPTIONS = "X-Frame-Options";
    private static final String HEADER_REFERRER_POLICY = "Referrer-Policy";
    private static final String HEADER_HSTS = "Strict-Transport-Security";

    @Override
    public Mono<Void> filter(final ServerWebExchange exchange, final GatewayFilterChain chain) {
        HttpHeaders headers = exchange.getResponse().getHeaders();
        // 用 set 而不是 add：响应头只应有单值，add 会在重定向等场景叠加出多份
        headers.set(HEADER_CONTENT_TYPE_OPTIONS, "nosniff");
        headers.set(HEADER_FRAME_OPTIONS, "SAMEORIGIN");
        headers.set(HEADER_REFERRER_POLICY, "no-referrer");
        if (isHttps(exchange.getRequest())) {
            headers.set(HEADER_HSTS, "max-age=31536000; includeSubDomains");
        }
        return chain.filter(exchange);
    }

    /**
     * 判定是否 HTTPS。经反向代理终结 TLS 时，原始协议在 {@code X-Forwarded-Proto} 里。
     */
    private boolean isHttps(ServerHttpRequest request) {
        String forwardedProto = request.getHeaders().getFirst("X-Forwarded-Proto");
        if (forwardedProto != null) {
            return "https".equalsIgnoreCase(forwardedProto.trim());
        }
        return "https".equalsIgnoreCase(request.getURI().getScheme());
    }

    @Override
    public int getOrder() {
        // 紧跟在时间头之后、业务过滤器之前：验签失败等短路响应也要带上安全头
        return Ordered.HIGHEST_PRECEDENCE + 1;
    }
}
