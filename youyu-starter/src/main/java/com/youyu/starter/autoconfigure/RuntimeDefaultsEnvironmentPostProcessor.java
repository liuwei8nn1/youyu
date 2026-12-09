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
 * Spring Boot 4 默认已经是 {@code server.shutdown=graceful} 与
 * {@code spring.lifecycle.timeout-per-shutdown-phase=30s}，这里显式写出来，
 * 避免未来 Boot 默认值变化导致行为漂移，也让停机预算在代码里可见。
 * <p>
 * 不在本类的停机相关配置：
 * <ul>
 *   <li>动态线程池的 {@code await-termination-seconds}：默认 5s，可按池配置，在
 *       {@code DynamicThreadPoolManager} 注册 Bean 时生效；多个池串行等待；</li>
 *   <li>K8s 的 {@code terminationGracePeriodSeconds}：部署侧配置，建议 60–90s。</li>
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

		// 优雅停机：显式声明，避免升级后 Boot 默认值变化
		defaults.put("server.shutdown", "graceful");
		defaults.put("spring.lifecycle.timeout-per-shutdown-phase", "30s");

		// Actuator / 探针 / 指标
		defaults.put("management.endpoints.web.exposure.include", "health,info,prometheus,serviceregistry");
		defaults.put("management.endpoint.health.probes.enabled", "true");
		defaults.put("management.metrics.tags.application", "${spring.application.name}");
		defaults.put("management.metrics.distribution.percentiles-histogram.http.server.requests", "true");

		// 定时任务 / 平台 @Async 执行器停机等待；虚拟线程执行器不读这组参数
		defaults.put("spring.task.scheduling.shutdown.await-termination", "true");
		defaults.put("spring.task.scheduling.shutdown.await-termination-period", "5s");
		defaults.put("spring.task.execution.shutdown.await-termination", "true");
		defaults.put("spring.task.execution.shutdown.await-termination-period", "5s");

		environment.getPropertySources().addLast(new MapPropertySource(PROPERTY_SOURCE_NAME, defaults));
	}
}
