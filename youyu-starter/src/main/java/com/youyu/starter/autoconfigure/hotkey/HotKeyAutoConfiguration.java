package com.youyu.starter.autoconfigure.hotkey;

import com.youyu.framework.hotkey.HotKeyDetector;
import com.youyu.framework.hotkey.HotKeyProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(HotKeyProperties.class)
@ConditionalOnProperty(prefix = "youyu.hotkey", name = "enabled", havingValue = "true", matchIfMissing = true)
public class HotKeyAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean(MeterRegistry.class)
	public HotKeyDetector hotKeyDetector(MeterRegistry meterRegistry, HotKeyProperties properties) {
		return new HotKeyDetector(meterRegistry, properties.getMaxTrackedKeys());
	}
}