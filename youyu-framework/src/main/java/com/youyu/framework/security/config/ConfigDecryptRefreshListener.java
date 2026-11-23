package com.youyu.framework.security.config;

import org.springframework.cloud.context.environment.EnvironmentChangeEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Nacos 运行时配置刷新的解密监听器
 * <p>
 * {@link ConfigDecryptApplicationContextInitializer} 只在启动时执行一次。服务运行期间在 Nacos 上修改
 * 配置后，ContextRefresher 会用新的密文替换 PropertySource，随后 EnvironmentChangeEvent 触发
 * ConfigurationPropertiesRebinder 重新绑定属性、refresh-scope 的 Bean（如数据源）销毁重建。
 * <p>
 * 本监听器在 EnvironmentChangeEvent 时重跑解密，order 取最高优先级，
 * 保证先于 ConfigurationPropertiesRebinder 完成解密。解密逻辑幂等，事件多次触发亦安全。
 * <p>
 * 由 {@link ConfigDecryptAutoConfiguration} 注册为 Bean，不走组件扫描。
 */
public class ConfigDecryptRefreshListener implements ApplicationListener<EnvironmentChangeEvent>, Ordered {

	private final ConfigurableEnvironment environment;

	public ConfigDecryptRefreshListener(ConfigurableEnvironment environment) {
		this.environment = environment;
	}

	@Override
	public int getOrder() {
		return Ordered.HIGHEST_PRECEDENCE;
	}

	@Override
	public void onApplicationEvent(EnvironmentChangeEvent event) {
		ConfigDecryptSupport.decryptAll(environment);
	}
}
