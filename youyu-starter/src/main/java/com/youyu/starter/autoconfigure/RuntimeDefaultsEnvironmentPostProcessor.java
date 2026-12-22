package com.youyu.starter.autoconfigure;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * 运行时默认值：优雅停机、Actuator/探针/指标、定时任务停机等待。
 * <p>
 * 以最低优先级 {@code addLast} 加入，application.yml / profile / Nacos / 环境变量 /
 * 命令行的显式配置都能覆盖。
 * <p>
 * 优雅停机：{@code server.shutdown=graceful}（Boot 4 默认）。每阶段等待上限显式写成
 * {@code spring.lifecycle.timeout-per-shutdown-phase=10s}，避免未来 Boot 默认值变化，
 * 也让 K8s 的停机预算在代码里可见。
 * <p>
 * 不在本类的停机相关配置：
 * <ul>
 *   <li>Nacos 注销后的等待 {@code spring.cloud.nacos.discovery.graceful-shutdown-wait-time}：
 *       不覆盖，保留 SCA 默认的 10s（preStop 已摘过流，这段作为兜底等待）；</li>
 *   <li>动态线程池的 {@code await-termination-seconds}：默认 10s，可按池配置，在
 *       {@code DynamicThreadPoolManager} 注册 Bean 时生效；多个池串行等待；</li>
 *   <li>K8s 的 {@code terminationGracePeriodSeconds}：部署侧配置，建议 90s。</li>
 * </ul>
 */
public class RuntimeDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

	private static final String PROPERTY_SOURCE_NAME = "youyuRuntimeDefaults";

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
		Map<String, Object> defaults = new LinkedHashMap<>();

		// 优雅停机：显式声明，避免升级后 Boot 默认值变化；在途 HTTP 上限 10s（Boot 默认 30s）
		defaults.put("server.shutdown", "graceful");
		defaults.put("spring.lifecycle.timeout-per-shutdown-phase", "10s");

		// Actuator / 探针 / 指标
		defaults.put("management.endpoints.web.exposure.include", "health,info,prometheus,serviceregistry");
		defaults.put("management.endpoint.health.probes.enabled", "true");
		defaults.put("management.metrics.tags.application", "${spring.application.name}");
		defaults.put("management.metrics.distribution.percentiles-histogram.http.server.requests", "true");

		// 定时任务 / 平台 @Async 执行器停机等待；虚拟线程执行器不读这组参数
		defaults.put("spring.task.scheduling.shutdown.await-termination", "true");
		defaults.put("spring.task.scheduling.shutdown.await-termination-period", "10s");
		defaults.put("spring.task.execution.shutdown.await-termination", "true");
		defaults.put("spring.task.execution.shutdown.await-termination-period", "10s");

		environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
	}
}