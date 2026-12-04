package com.youyu.framework.hotkey;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 热 key 检测配置。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "youyu.hotkey")
public class HotKeyProperties {

	/** 是否启用热 key 检测，默认开启 */
	private boolean enabled = true;

	/** 最大追踪的 key 数量，超出后按 Caffeine 的淘汰策略（近似 LRU）逐出 */
	private long maxTrackedKeys = 100_000L;
}