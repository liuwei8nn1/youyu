package com.youyu.gateway.config;

import com.youyu.gateway.predicate.NotInternalRoutePredicateFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 内部接口路由守卫
 * <p>
 * <b>要解决的问题</b>：网关路由是「外部路径 → 剥前 N 段 → 下游路径」的映射。
 * 只要某条路由写成 {@code Path=/api/{服务}/**} + {@code StripPrefix=2}，外部请求
 * {@code /api/{服务}/internal/xxx} 就会还原成 {@code /internal/xxx} 打到该服务的内部接口。
 * 换句话说，<b>有 {@code /**} 路由的服务，其 internal 端点默认就是对外可达的</b>，
 * 「internal 路径不写进 Path 谓词」这个约定本身挡不住任何东西。
 * <p>
 * <b>本类的职责</b>：逐条检查路由定义，缺少
 * {@link NotInternalRoutePredicateFactory#PREDICATE_NAME} 谓词的路由一律判为违规。
 * 这样「新增路由忘了加 NotInternal」会被当场发现，而不是等到某天被人发现
 * 内部接口能被公网调用。
 * <p>
 * <b>两个触发时机，强度不同</b>：
 * <ul>
 *   <li><b>启动时</b>（{@link ApplicationRunner}）：违规<b>抛异常阻止启动</b>，
 *       进程根本起不来。这是主要防线。</li>
 *   <li><b>路由热更新时</b>（{@link RefreshRoutesEvent}）：网关 prod profile 的 nacos 配置
 *       是 {@code refresh-enabled: true}，路由能被配置中心动态改写，启动时通过不代表
 *       后续新增的路由也合规。此处<b>只能记 ERROR 日志</b> —— 事件监听器里抛出的异常
 *       会被 Spring 的事件多播器吞掉并记日志，拦不住一个已经跑起来的进程。
 *       真正兜底的是 {@code InternalPathBlockFilter}（运行层按下游实际 URL 判 403），
 *       它对配置漂移是 fail-closed 的，不依赖本类。</li>
 * </ul>
 * <p>
 * 与 {@code InternalPathBlockFilter} 的关系：Filter 是运行时兜底（漂移了也 403），
 * 本类是配置层强制（漏了起不来）。两者叠加，任一层失效另一层仍能挡住。
 * <p>
 * <b>已知局限</b>：只校验来自配置文件（nacos）的 {@link RouteDefinition}。
 * 用 Java DSL（{@code RouteLocator} Bean）注册的路由不在校验范围内 —— 因此
 * 本项目的路由约定是「一律写在 yml 里」，不要用 Java DSL 加路由。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InternalRouteGuard implements ApplicationRunner {

    private final RouteDefinitionLocator routeDefinitionLocator;

    @Override
    public void run(final ApplicationArguments args) {
        // 启动阶段：违规直接抛异常，让进程起不来
        final List<String> missing = findRoutesMissingNotInternal();
        if (!missing.isEmpty()) {
            throw new IllegalStateException(buildErrorMessage("启动", missing));
        }
    }

    /**
     * 路由热更新时复检
     * <p>
     * 监听器内抛出的异常不会中断已运行的进程，因此这里以 ERROR 日志暴露问题，
     * 兜底交给 {@code InternalPathBlockFilter}。
     */
    @EventListener(RefreshRoutesEvent.class)
    public void onRoutesRefreshed(final RefreshRoutesEvent event) {
        final List<String> missing = findRoutesMissingNotInternal();
        if (missing.isEmpty()) {
            return;
        }
        final String message = buildErrorMessage("路由热更新", missing);
        log.error(message);
        throw new IllegalStateException(message);
    }

    /**
     * 找出缺少 NotInternal 谓词的路由 ID
     *
     * @return 违规路由 ID 列表，未加载到路由时返回空列表
     */
    private List<String> findRoutesMissingNotInternal() {
        final List<RouteDefinition> definitions =
                routeDefinitionLocator.getRouteDefinitions().collectList().block();

        if (definitions == null || definitions.isEmpty()) {
            log.warn("未加载到任何网关路由定义，跳过内部接口路由校验");
            return List.of();
        }

        final List<String> missing = definitions.stream()
                .filter(def -> !hasNotInternal(def))
                .map(RouteDefinition::getId)
                .toList();

        if (missing.isEmpty()) {
            log.info("内部接口路由校验通过，{} 条路由均已声明 {} 谓词",
                    definitions.size(), NotInternalRoutePredicateFactory.PREDICATE_NAME);
        }
        return missing;
    }

    private String buildErrorMessage(final String stage, final List<String> missing) {
        return String.format(
                "[%s] 网关路由缺少 %s 谓词，内部接口 /internal/** 会被外部请求经 StripPrefix 还原后访问。"
                        + "请在 nacos-config/gateway-service.yaml 的对应路由 predicates 下加一行 \"- %s=\"。违规路由: %s",
                stage,
                NotInternalRoutePredicateFactory.PREDICATE_NAME,
                NotInternalRoutePredicateFactory.PREDICATE_NAME,
                missing);
    }

    private boolean hasNotInternal(final RouteDefinition definition) {
        return definition.getPredicates().stream()
                .anyMatch(p -> NotInternalRoutePredicateFactory.PREDICATE_NAME.equals(p.getName()));
    }
}
