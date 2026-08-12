package com.youyu.framework;

import com.youyu.framework.context.EnvironmentListener;
import org.springframework.boot.SpringApplication;

/**
 * 基础启动类
 * <p>
 * 提供统一的启动方法，自动注册 EnvironmentListener
 *
 * @author LiuWei
 * @since 2026/4/20
 */
public abstract class BaseApplication {
	protected static void startup(Class<?> primarySource, String[] args) {
		SpringApplication application = new SpringApplication(primarySource);
		// 注意：此处必须通过 addListeners 手动注册，而非使用 @Component/@Bean 等 Spring 注入方式。
		// 原因：EnvironmentListener 监听的是 ApplicationEnvironmentPreparedEvent，
		// 该事件在 Spring 容器创建（ApplicationContext）之前就已触发，此时 Bean 扫描尚未开始，
		// Spring 的 DI 体系还未就绪，因此必须通过容器外方式提前注册监听器。
		application.addListeners(new EnvironmentListener());
		application.run(args);
	}
}
