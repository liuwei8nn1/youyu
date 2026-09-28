package com.youyu.gateway.predicate;

import com.youyu.gateway.filter.InternalPathBlockFilter;
import org.springframework.cloud.gateway.handler.predicate.AbstractRoutePredicateFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

import java.util.function.Predicate;

/**
 * 内部接口排除谓词
 * <p>
 * 无参数谓词：凡是请求路径中<b>含有 {@code internal} 路径段</b>，该路由一律不匹配。
 * <p>
 * <b>为什么必须有它</b>：约定「{@code /internal/**} 不写进任何 Path 谓词」是<b>不够</b>的。
 * 网关路由是「外部路径 → 剥离前 N 段 → 下游路径」的映射，只要某条路由写成
 * {@code Path=/api/{服务标识}/**} + {@code StripPrefix=2}，外部请求
 * {@code /api/{服务标识}/internal/xxx} 剥掉 {@code /api/{服务标识}} 后就会变成
 * {@code /internal/xxx}，<b>正好命中该服务的内部接口</b>。
 * 也就是说：只要服务有 {@code /**} 路由，它的所有 internal 端点就自动对外可达了。
 * <p>
 * 因此每条路由都必须显式声明本谓词。它零参数、不可能写错，
 * 配合 {@link InternalRouteGuard} 的启动校验，做到「漏写即启动失败」而非静默泄漏。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Component
public class NotInternalRoutePredicateFactory extends AbstractRoutePredicateFactory<NotInternalRoutePredicateFactory.Config> {

    /**
     * 内部路径段名（不含斜杠）
     */
    private static final String INTERNAL_SEGMENT = "internal";

    public NotInternalRoutePredicateFactory() {
        super(Config.class);
    }

    @Override
    public Predicate<ServerWebExchange> apply(Config config) {
        return exchange -> !isInternal(exchange);
    }

    /**
     * 判断请求是否为内部接口请求
     */
    public static boolean isInternal(final ServerWebExchange exchange) {
        return isInternalPath(exchange.getRequest().getPath().value());
    }

    /**
     * 判断路径是否指向内部接口。
     * <p>
     * <b>必须按「路径段」判断，不能只判断前缀</b>——这是本谓词最容易写错的地方：
     * <p>
     * 网关谓词看到的是<b>剥离前</b>的原始请求路径。外部攻击请求
     * {@code /api/user/internal/user/by-username} 的原始路径<b>并不以
     * {@code /internal/} 开头</b>，所以「只判断前缀」的写法会直接放行；
     * 而 {@code Path=/api/user/**} 匹配成功、{@code StripPrefix=2} 剥掉
     * {@code /api/user} 之后，下游收到的恰好是 {@code /internal/user/by-username}，
     * 内部接口被完整命中并返回数据。整条防线形同虚设。
     * <p>
     * 所以这里扫描<b>任意一个路径段</b>：只要某一段等于 {@code internal} 就判定为内部请求。
     * 该段名已被 {@code /internal/{服务标识}/**} 约定独占
     * （全库无任何对外端点使用 {@code internal} 作为路径段），
     * 因此这样判定不会误伤正常业务。
     * <p>
     * 另需注意：请求 {@code /internal/xxx}（无 {@code /api/{服务}} 前缀可剥）同样被拦。
     * 这类是配置漂移的兜底，正常情况下它匹配不到任何路由。
     *
     * @param path 原始请求路径，允许为 null
     * @return true 表示该路径指向内部接口
     */
    public static boolean isInternalPath(final String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        int from = 0;
        while (true) {
            int idx = path.indexOf(INTERNAL_SEGMENT, from);
            if (idx < 0) {
                return false;
            }
            int after = idx + INTERNAL_SEGMENT.length();
            // 段首：位于路径开头，或紧跟一个 '/'
            boolean segmentStart = idx == 0 || path.charAt(idx - 1) == '/';
            // 段尾：位于路径结尾，或紧跟一个 '/'
            boolean segmentEnd = after == path.length() || path.charAt(after) == '/';
            if (segmentStart && segmentEnd) {
                return true;
            }
            from = idx + 1;
        }
    }

    /**
     * 供 {@link InternalRouteGuard} 判断谓词是否存在
     */
    public static final String PREDICATE_NAME = "NotInternal";

    /**
     * 占位配置（本谓词无需参数）
     */
    public static class Config {
    }
}
