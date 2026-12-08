package com.youyu.starter.autoconfigure.management;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 运维默认值：优雅停机、Actuator 端点、健康探针。
 * <p>
 * 这些能力依赖 {@code spring-boot-starter-actuator}（已在 youyu-framework 引入），
 * 但 Spring Boot 默认只暴露 {@code health} / {@code info}，且不开优雅停机与 K8s 探针，
 * 导致「依赖装了、能力没生效」。
 * <p>
 * 这里在 environment 准备阶段追加一组最低优先级的默认值：
 * <ul>
 *   <li>{@code server.shutdown=graceful}：滚动发布 / 缩容时处理完在途请求再退出
 *       （Dockerfile 已设置 {@code STOPSIGNAL SIGTERM}）</li>
 *   <li>{@code management.endpoints.web.exposure.include}：暴露 Prometheus 抓取端点</li>
 *   <li>{@code management.endpoint.health.probes.enabled}：开启
 *       {@code /actuator/health/liveness} 与 {@code /actuator/health/readiness}；</li>
 *   <li>{@code management.metrics.tags.application}：全部指标统一打上
 *       {@code application="服务名"} 标签，Grafana 按服务过滤不用逐面板配；</li>
 *   <li>{@code management.metrics.distribution.percentiles-histogram.http.server.requests}：
 *       HTTP 耗时直方图，PromQL 的 {@code histogram_quantile} 才能算 P95/P99。</li>
 * </ul>
 * 本地 {@code application.yml} 与 Nacos 中的显式配置优先级更高，可逐项覆盖。
 */
public class ManagementDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

	private static final String PROPERTY_SOURCE_NAME = "youyuManagementDefaults";

	@Override
	public int getOrder() {
		// 晚于本地配置文件加载，保证默认值处于最低优先级
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		Map<String, Object> defaults = new LinkedHashMap<>();
		defaults.put("server.shutdown", "graceful");
		defaults.put("spring.lifecycle.timeout-per-shutdown-phase", "30s");
		defaults.put("management.endpoints.web.exposure.include", "health,info,prometheus");
		defaults.put("management.endpoint.health.probes.enabled", "true");
		defaults.put("management.metrics.tags.application", "${spring.application.name}");
		defaults.put("management.metrics.distribution.percentiles-histogram.http.server.requests", "true");
		environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
	}
}
