package com.youyu.gateway.filter;

import tools.jackson.core.JacksonException;
import com.youyu.common.util.JacksonJsonUtil;
import tools.jackson.databind.json.JsonMapper;
import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.model.Result;
import com.youyu.gateway.predicate.NotInternalRoutePredicateFactory;
import com.youyu.common.i18n.I18N;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.URI;

/**
 * 内部接口路径拦截器（全局过滤器，运行时最后一道闸）
 * <p>
 * <b>背景</b>：各服务的内部接口统一放在 {@code /internal/{服务标识}/**} 下，
 * 只允许服务间直连（{@code service.url} / Nacos 服务发现）访问，外部流量一律禁止。
 * <p>
 * <b>为什么「internal 路径不写进 Path 谓词」这个约定单独是不够的</b>：
 * 网关路由的本质是「外部路径 → 剥掉前 N 段 → 下游路径」的映射。
 * 只要某条路由写成 {@code Path=/api/{服务}/**} + {@code StripPrefix=2}，
 * 外部请求 {@code /api/{服务}/internal/xxx} 剥掉 {@code /api/{服务}} 后就会变成
 * {@code /internal/xxx}，<b>正好命中该服务的内部接口</b>。
 * 也就是说：<b>有 {@code /**} 路由的服务，它的所有 internal 端点默认就是对外可达的</b>。
 * <p>
 * 所以隔离是三层叠加的，本类只是其中的运行时兜底：
 * <ol>
 *   <li><b>配置层</b>：每条路由显式声明 {@code NotInternal=} 谓词（见
 *       {@link NotInternalRoutePredicateFactory}）。该谓词按<b>路径段</b>匹配
 *       {@code internal}，因此 {@code /api/{服务}/internal/xxx} 匹配不到任何路由 → 404</li>
 *   <li><b>启动层</b>：{@code com.youyu.gateway.config.InternalRouteGuard} 逐条校验路由定义，
 *       缺少 {@code NotInternal} 谓词<b>直接阻止启动</b>，杜绝「新增路由忘加」</li>
 *   <li><b>运行层（本类）</b>：按<b>剥离前缀后的下游实际 URL</b> 判定，
 *       指向 internal 的一律 403 并打 ERROR 日志。前两层是配置正确性保证，
 *       本层保证「即使配置出问题也不会真的漏出去」</li>
 * </ol>
 * <p>
 * <b>为什么必须放在 StripPrefix 之后执行（order 的由来）</b>：
 * 本类的判断依据是「下游真正会收到什么路径」。而 {@code StripPrefix} 的改写发生在
 * {@code RouteToRequestUrlFilter}（order=10000）之前、{@code NettyRoutingFilter}
 * （order={@code LOWEST_PRECEDENCE}）之后才真正发出请求，因此本类 order 取
 * {@code LOWEST_PRECEDENCE - 1}：既能拿到 {@code gatewayRequestUrl} 这个已还原的目标地址，
 * 又保证在请求发出去之前拦下。
 * <p>
 * <b>如果本类运行在 StripPrefix 之前会怎样</b>：它读到的仍是
 * {@code /api/{服务}/internal/xxx}，判不出 internal，于是<b>直接放行</b> ——
 * 防线看似存在实则完全无效。判断逻辑与执行时机必须同时正确，缺一不可。
 * <p>
 * <b>为什么本层不能省</b>：内部接口按约定不加 {@code @Permission}（Feign 调用不带
 * {@code YY-User-Id}，{@code UserInfo} 为 {@code EMPTY}，任何权限校验都会 fail closed 拒绝），
 * 也就是<b>下游服务自身没有任何防线</b>。一旦路由配置漂移，网关这层是最后一道闸。
 * <p>
 * <b>仍不在本类保护范围内</b>：服务端口若直接对外暴露、绕过网关，则完全不受保护 ——
 * 服务端口不对外是<b>网络层</b>的责任，见 {@code docs/规范/安全规范.md}。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@Component
public class InternalPathBlockFilter implements GlobalFilter, Ordered {

    private final JsonMapper objectMapper = JacksonJsonUtil.applyDefaults(JsonMapper.builder()).build();

    @Override
    public Mono<Void> filter(final ServerWebExchange exchange, final GatewayFilterChain chain) {
        // 1) 以「网关即将发往下游的真实 URL」为准（已应用 StripPrefix / RewritePath）
        final URI downstreamUri = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR);
        final String downstreamPath = downstreamUri != null ? downstreamUri.getPath() : null;
        if (NotInternalRoutePredicateFactory.isInternalPath(downstreamPath)) {
            return reject(exchange, downstreamPath);
        }

        // 2) 再看原始请求路径：拦住 /internal/xxx 这类「没有 /api/{服务} 前缀可剥」的漂移请求。
        //    正常路由下它匹配不到任何路由，走不到这里；这里只兜 StripPrefix=0 的 /** 兜底路由。
        final String rawPath = exchange.getRequest().getPath().value();
        if (NotInternalRoutePredicateFactory.isInternalPath(rawPath)) {
            return reject(exchange, rawPath);
        }

        return chain.filter(exchange);
    }

    /**
     * 写入 403 响应
     *
     * @param exchange  当前请求上下文
     * @param hitPath   命中的 internal 路径，用于定位是哪条路由配置漏了
     */
    private Mono<Void> reject(final ServerWebExchange exchange, final String hitPath) {
        log.error("外部请求命中内部接口路径，已拒绝。downstreamPath={} rawPath={} route={} "
                        + "remoteAddr={} host={} —— 说明网关路由配置泄漏了 internal 路径，"
                        + "请检查 nacos-config/gateway-service.yaml 的 Path/StripPrefix",
                hitPath, exchange.getRequest().getPath().value(),
                exchange.getAttributeOrDefault(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, null),
                exchange.getRequest().getRemoteAddress(),
                exchange.getRequest().getHeaders().getFirst("Host"));
        return writeForbidden(exchange);
    }

    /**
     * 写入 403 响应
     */
    private Mono<Void> writeForbidden(final ServerWebExchange exchange) {
        final ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.FORBIDDEN);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        // body code 用数值业务码；此前误把 i18n key 当 code 返回，前端拿不到可分支的码
        final Result<Void> result = Result.error(Result.PERMISSION_DENIED,
                I18N.resolve(BaseI18nKey.AUTH_PERMISSION_DENIED, exchange.getLocaleContext().getLocale()));
        try {
            final byte[] bytes = objectMapper.writeValueAsBytes(result);
            final DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (JacksonException e) {
            log.error("序列化内部接口拒绝响应失败", e);
            return response.setComplete();
        }
    }

    @Override
    public int getOrder() {
        // 必须在 RouteToRequestUrlFilter(10000) 之后、NettyRoutingFilter(LOWEST_PRECEDENCE) 之前：
        // 前者决定 gatewayRequestUrl（StripPrefix 已生效），后者才是真正发出请求。
        // LOWEST_PRECEDENCE - 1 同时满足两个约束，且不依赖 10000 这个具体数值。
        return Ordered.LOWEST_PRECEDENCE - 1;
    }
}