package com.youyu.starter.autoconfigure.hotkey;

import com.youyu.framework.hotkey.HotKeyDetector;
import com.youyu.framework.hotkey.HotKeyProperties;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.micrometer.metrics.autoconfigure.MetricsAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(HotKeyProperties.class)
@ConditionalOnProperty(prefix = "youyu.hotkey", name = "enabled", havingValue = "true", matchIfMissing = true)
// 必须排在 MetricsAutoConfiguration 之后，否则 @ConditionalOnBean(MeterRegistry) 可能因顺序不确定而误跳过装配
@AutoConfigureAfter(MetricsAutoConfiguration.class)
public class HotKeyAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean
	@ConditionalOnBean(MeterRegistry.class)
	public HotKeyDetector hotKeyDetector(MeterRegistry meterRegistry, HotKeyProperties properties) {
		return new HotKeyDetector(meterRegistry, properties.getMaxTrackedKeys());
	}
}