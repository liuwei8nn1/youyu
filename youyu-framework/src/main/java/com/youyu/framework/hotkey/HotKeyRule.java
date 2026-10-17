package com.youyu.framework.hotkey;

/**
 * 热 key 判定规则。
 *
 * @param windowSeconds 统计窗口长度（秒），取值范围 1~60
 * @param threshold     窗口内加权计数达到该值即判定为热 key
 */
public record HotKeyRule(int windowSeconds, long threshold) {

	public HotKeyRule {
		if (windowSeconds < 1 || windowSeconds > 60) {
			throw new IllegalArgumentException("windowSeconds must be 1-60, got " + windowSeconds);
		}
		if (threshold < 1) {
			throw new IllegalArgumentException("threshold must be >= 1, got " + threshold);
		}
	}
}