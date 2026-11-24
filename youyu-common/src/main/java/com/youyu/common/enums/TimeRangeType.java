package com.youyu.common.enums;

import java.time.Duration;

import lombok.Getter;

/**
 * 查询时间范围的语义类型
 * <p>
 * <b>只有「时长」语义，没有「日切」语义</b>。{@code 今天 / 昨天 / 本周} 这类概念依赖「谁的今天」，
 * 必须绑定时区才有意义；项目当前定位为单一业务时区，这类语义由前端按本地日历计算后，
 * 以 {@link #CUSTOM} + 具体时刻的形式传入，服务端只负责校验，不猜时区。
 * <p>
 * 因此这里每一项都表示 <b>{@code now} 往前推一段物理时长</b>，与任何时区无关：
 * {@code LAST_1_DAY} 是「最近 24 小时」，不是「今天」。
 * <p>
 * 语义型与绝对型的取舍：语义型（除 {@link #CUSTOM} 外）由服务端解析，
 * 保证 H5 / 小程序 / App / 开放 API 各端算出的区间完全一致，且「最多查一年」这类
 * 上限约束无法被前端绕过。
 */
@Getter
public enum TimeRangeType {

	/**
	 * 最近 1 小时
	 */
	LAST_1_HOUR("最近 1 小时", Duration.ofHours(1)),

	/**
	 * 最近 1 天（24 小时）
	 */
	LAST_1_DAY("最近 1 天", Duration.ofDays(1)),

	/**
	 * 最近 3 天
	 */
	LAST_3_DAYS("最近 3 天", Duration.ofDays(3)),

	/**
	 * 最近 7 天
	 */
	LAST_7_DAYS("最近 7 天", Duration.ofDays(7)),

	/**
	 * 最近 30 天
	 */
	LAST_30_DAYS("最近 30 天", Duration.ofDays(30)),

	/**
	 * 最近 90 天
	 */
	LAST_90_DAYS("最近 90 天", Duration.ofDays(90)),

	/**
	 * 自定义区间：由调用方显式提供 startTime / endTime
	 */
	CUSTOM("自定义区间", null);

	/**
	 * 该语义对应的物理时长；{@link #CUSTOM} 为 {@code null}
	 */
	private final Duration duration;

	/**
	 * 中文描述，用于日志与提示文案
	 */
	private final String description;

	TimeRangeType(String description, Duration duration) {
		this.description = description;
		this.duration = duration;
	}

	/**
	 * 是否为「时长型」语义（非 {@link #CUSTOM}）
	 *
	 * @return true 表示由服务端按 now 推算区间
	 */
	public boolean isDurationBased() {
		return duration != null;
	}

}
