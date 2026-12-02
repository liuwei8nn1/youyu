package com.youyu.gateway;

import com.youyu.gateway.filter.InternalPathBlockFilter;
import com.youyu.gateway.predicate.NotInternalRoutePredicateFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.filter.FilterDefinition;
import org.springframework.cloud.gateway.filter.RouteToRequestUrlFilter;
import org.springframework.cloud.gateway.filter.factory.GatewayFilterFactory;
import org.springframework.cloud.gateway.filter.factory.StripPrefixGatewayFilterFactory;
import org.springframework.cloud.gateway.handler.predicate.PathRoutePredicateFactory;
import org.springframework.cloud.gateway.handler.predicate.PredicateDefinition;
import org.springframework.cloud.gateway.handler.predicate.RoutePredicateFactory;
import org.springframework.cloud.gateway.route.InMemoryRouteDefinitionRepository;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionRouteLocator;
import org.springframework.cloud.gateway.support.ConfigurationService;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.validation.beanvalidation.OptionalValidatorFactoryBean;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内部接口隔离的回归测试。
 * <p>
 * <b>为什么这些断言必须存在</b>：本项目「internal 接口不对外」这条安全边界完全建立在
 * 两处配置/代码之上，任何一处被改错都不会有编译错误、不会有启动报错，只会
 * <b>悄悄地把内部接口暴露到公网</b>。因此把两个最容易踩的坑固化成测试：
 * <ol>
 *   <li><b>零参数谓词 {@code NotInternal=} 在 Spring Cloud Gateway 5 里能不能绑上</b>。
 *       {@code NotInternalRoutePredicateFactory.Config} 是个空类，短格式 {@code NotInternal=}
 *       解析出来的 args 是一个<b>空 Map</b>（{@code StringUtils.tokenizeToStringArray("")}
 *       返回空数组）。若框架处理不了「无字段 + 空 args」，绑定会直接抛异常，
 *       <b>网关根本起不来</b>。这个风险静态检查看不出来，只能跑。</li>
 *   <li><b>判据必须是「路径段」而不是「前缀」</b>。外部请求
 *       {@code /api/user/internal/user/by-username} 的原始路径并不以 {@code /internal/} 开头，
 *       但 {@code Path=/api/user/**} 匹配成功、{@code StripPrefix=2} 之后下游收到的正是
 *       {@code /internal/user/by-username}。用前缀判断等于完全没拦。</li>
 * </ol>
 *
 * @author LiuWei
 * @since 2026/9/28
 */
class NotInternalRouteIsolationTest {

    /** 复刻 nacos-config/gateway-service.yaml 中 user-service 那条路由的关键部分 */
    private static final String PATH_ARG = "/api/user/**";

    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(NotInternalRoutePredicateFactory.class);
        context.registerBean(PathRoutePredicateFactory.class,
                () -> new PathRoutePredicateFactory(
                        new org.springframework.boot.webflux.autoconfigure.WebFluxProperties()));
        context.registerBean(StripPrefixGatewayFilterFactory.class);
        context.refresh();
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    @DisplayName("零参数谓词 NotInternal= 在 SCG 5 能完成绑定，网关不会因配置格式起不来")
    void zeroArgPredicateBindsSuccessfully() {
        final Route route = resolveRoute();
        assertNotNull(route, "路由应能被解析出来");
        assertEquals("user-protected", route.getId());
    }

    @Test
    @DisplayName("经 StripPrefix 还原后能命中 internal 接口的攻击路径不匹配任何路由")
    void attackPathViaStripPrefixIsRejected() {
        final Route route = resolveRoute();

        // 正常业务路径：/api/user + /profile -> 下游 /profile
        assertTrue(matches(route, "/api/user/profile"),
                "/api/user/profile 应当正常匹配并转发");

        // 攻击路径：/api/user + /internal/user/by-username -> 下游 /internal/user/by-username
        assertFalse(matches(route, "/api/user/internal/user/by-username"),
                "带 internal 路径段的请求必须在路由匹配阶段就被排除，否则 StripPrefix 之后会命中内部接口");
    }

    @Test
    @DisplayName("isInternalPath 按路径段判定，不受前缀/相似词干扰")
    void isInternalPathDetectsSegmentNotPrefix() {
        // 必须判定为 internal
        assertTrue(NotInternalRoutePredicateFactory.isInternalPath("/internal/user/by-username"));
        assertTrue(NotInternalRoutePredicateFactory.isInternalPath("/api/user/internal/user/by-username"));
        assertTrue(NotInternalRoutePredicateFactory.isInternalPath("/api/basics/internal/x"));
        assertTrue(NotInternalRoutePredicateFactory.isInternalPath("/api/user/profile/internal"));
        assertTrue(NotInternalRoutePredicateFactory.isInternalPath("/internal"));

        // 不应误判：internal 只是某个字符串的一部分
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath("/api/user/profile"));
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath("/api/user/internals"));
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath("/api/user/xinternal"));
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath("/api/user/internal-detail"));
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath("/api/user/profileInternal"));

        // 边界
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath(null));
        assertFalse(NotInternalRoutePredicateFactory.isInternalPath(""));
    }

    @Test
    @DisplayName("拦截 Filter 必须在 StripPrefix 生效之后、真正发请求之前执行")
    void blockFilterOrderIsAfterRouteUrlResolution() {
        final int filterOrder = new InternalPathBlockFilter().getOrder();
        final int resolveOrder = new RouteToRequestUrlFilter().getOrder();

        assertTrue(filterOrder > resolveOrder,
                "拦截 Filter 必须晚于 RouteToRequestUrlFilter(" + resolveOrder
                        + ")，否则读到的还是剥离前缀前的原始路径，判不出 internal 会直接放行");
        assertEquals(Ordered.LOWEST_PRECEDENCE - 1, filterOrder,
                "必须早于 NettyRoutingFilter(LOWEST_PRECEDENCE) 执行，请求才真的发不出去");
    }

    /**
     * 按网关配置的方式构造一条路由并解析成 {@link Route}
     */
    private Route resolveRoute() {
        final RouteDefinition definition = new RouteDefinition();
        definition.setId("user-protected");
        definition.setUri(URI.create("http://localhost:9005"));
        // PredicateDefinition(String) 正是 Spring Boot 绑定器把
        // "spring.cloud.gateway...routes[0].predicates[0]" 这个字符串转成对象时走的构造器，
        // 因此这里用字符串形式构造 = 复现真实的 yml 绑定行为
        definition.setPredicates(List.of(
                new PredicateDefinition("Path=" + PATH_ARG),
                new PredicateDefinition("NotInternal=")));
        final FilterDefinition stripPrefix = new FilterDefinition("StripPrefix=2");
        definition.setFilters(List.of(stripPrefix));

        final InMemoryRouteDefinitionRepository repository = new InMemoryRouteDefinitionRepository();
        repository.save(Mono.just(definition)).block();

        final ConfigurationService configurationService = new ConfigurationService(
                context.getBeanFactory(),
                DefaultConversionService::new,
                OptionalValidatorFactoryBean::new);
        configurationService.setApplicationEventPublisher(context);

        final RouteDefinitionRouteLocator locator = new RouteDefinitionRouteLocator(
                repository,
                context.getBeansOfType(RoutePredicateFactory.class).values().stream().toList(),
                context.getBeansOfType(GatewayFilterFactory.class).values().stream().toList(),
                new GatewayProperties(),
                configurationService);

        final List<Route> routes = locator.getRoutes().collectList().block();
        assertNotNull(routes, "getRoutes() 不应返回 null");
        assertEquals(1, routes.size(), "应恰好解析出 1 条路由");
        return routes.get(0);
    }

    /**
     * 用给定路径匹配路由的谓词（只测路由匹配阶段，不发真实请求）
     */
    private boolean matches(final Route route, final String path) {
        final MockServerWebExchange exchange =
                MockServerWebExchange.from(MockServerHttpRequest.get(path));
        // AsyncPredicate.apply 返回的是 Publisher，用 Mono.from 包一层才能 block
        return Boolean.TRUE.equals(Mono.from(route.getPredicate().apply(exchange)).block());
    }
}
