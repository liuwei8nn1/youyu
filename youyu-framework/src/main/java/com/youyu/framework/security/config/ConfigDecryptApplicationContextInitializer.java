package com.youyu.framework.security.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * 第二道解密 + 启动日志回放
 * <p>
 * 这里做两件事：
 * <ol>
 *   <li><b>回放启动日志</b>：{@link ConfigDecryptSupport} 用的是 {@code DeferredLog} ——
 *       {@link ConfigDecryptEnvironmentPostProcessor} 跑的时候日志系统还没初始化，
 *       直接打会丢。到本阶段（context 初始化）日志已就绪，一次性补上。</li>
 *   <li><b>再解一遍</b>（幂等）。本项目用 {@code spring.config.import: nacos:...}（ConfigData API），
 *       Nacos 配置在上一个阶段就已加载、由 EnvironmentPostProcessor 解过了，所以这一步主要不是
 *       为它服务，而是兜底<b>老式 bootstrap 上下文</b>：那种模式下 Nacos 由
 *       {@code PropertySourceBootstrapConfiguration}（order = {@code HIGHEST_PRECEDENCE + 10}）
 *       在本阶段以 {@code bootstrapProperties} 复合源 addFirst 插入，先前的 EnvironmentPostProcessor
 *       根本看不到它。</li>
 * </ol>
 * order 取 {@link Ordered#LOWEST_PRECEDENCE}，保证排在 {@code PropertySourceBootstrapConfiguration}
 * 之后、Bean 初始化之前完成解密。
 */
public class ConfigDecryptApplicationContextInitializer implements ApplicationContextInitializer<ConfigurableApplicationContext>, Ordered {

	@Override
	public int getOrder() {
		return Ordered.LOWEST_PRECEDENCE;
	}

	@Override
	public void initialize(ConfigurableApplicationContext applicationContext) {
		// 日志系统此时已就绪：先回放 EnvironmentPostProcessor 阶段被缓冲的启动日志，
		// 否则「解密了哪些配置项」在启动日志里看不到，排查时容易误判成功能未生效
		ConfigDecryptSupport.replayLogs();
		ConfigurableEnvironment environment = applicationContext.getEnvironment();
		ConfigDecryptSupport.decryptAll(environment);
	}
}
