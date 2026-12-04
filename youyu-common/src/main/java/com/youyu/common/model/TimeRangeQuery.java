package com.youyu.common.model;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import com.youyu.common.enums.TimeRangeType;

import lombok.Data;

/**
 * 时间范围查询条件
 * <p>
 * 供各服务的分页查询 DTO 继承，前端参数保持扁平：{@code ?range=LAST_7_DAYS} 或
 * {@code ?range=CUSTOM&startTime=...&endTime=...}。
 * <p>
 * <b>为什么语义型由服务端算</b>：
 * <ul>
 *   <li>多端一致：H5 / 小程序 / App / 开放 API 各自计算「最近 3 天」，边界必然出现分歧</li>
 *   <li>上限可控：{@link #MAX_SPAN} 只有服务端能强制执行，前端传任何值都会被校验</li>
 *   <li>契约稳定：把「最近 3 天」写进接口，比让前端传两个时间戳更不容易被改错</li>
 * </ul>
 * <p>
 * <b>为什么同时保留绝对型（{@link TimeRangeType#CUSTOM}）</b>：报表导出这类场景用户会自己选区间，
 * 服务端无法用语义表达。但绝对型必须走同样的跨度校验。
 * <p>
 * 入参时间格式为 ISO-8601 且必须带偏移量（如 {@code 2026-11-21T11:00:00+08:00}），
 * 裸时间串 {@code 2026-11-21 11:00:00} 无法定位到时间轴上的点，不予接受。
 */
@Data
public class TimeRangeQuery {

	/**
	 * 单次查询允许的最大跨度
	 * <p>
	 * 防止 {@code startTime=1970-01-01} 这类入参导致全表扫描。需要更大跨度时走异步导出。
	 */
	public static final Duration MAX_SPAN = Duration.ofDays(366);

	/**
	 * 未指定 {@link #range} 时的默认语义
	 */
	public static final TimeRangeType DEFAULT_RANGE = TimeRangeType.LAST_7_DAYS;

	/**
	 * 时间范围语义；为空时取 {@link #DEFAULT_RANGE}
	 */
	private TimeRangeType range;

	/**
	 * 区间起点（含），仅 {@link TimeRangeType#CUSTOM} 时生效
	 */
	private Instant startTime;

	/**
	 * 区间终点（不含），仅 {@link TimeRangeType#CUSTOM} 时生效
	 */
	private Instant endTime;

	/**
	 * 按当前时刻解析出实际查询区间
	 *
	 * @return 左闭右开的时间区间
	 */
	public InstantRange resolve() {
		return resolve(Instant.now());
	}

	/**
	 * 按指定时刻解析出实际查询区间
	 * <p>
	 * 显式传入 {@code now} 而非内部直接调用 {@link Instant#now()}，是为了让边界计算可测试。
	 *
	 * @param now 计算基准时刻
	 * @return 左闭右开的时间区间
	 * @throws IllegalArgumentException 参数组合非法或跨度超限时抛出
	 */
	public InstantRange resolve(Instant now) {
		Objects.requireNonNull(now, "计算基准时刻不能为空");

		TimeRangeType type = (range == null) ? DEFAULT_RANGE : range;

		if (type == TimeRangeType.CUSTOM) {
			if (startTime == null || endTime == null) {
				throw new IllegalArgumentException(I18N.msg(BaseI18nKey.RANGE_CUSTOM_REQUIRES_BOUNDS));
			}
			InstantRange custom = InstantRange.of(startTime, endTime);
			assertWithinMaxSpan(custom);
			return custom;
		}

		// 语义型与绝对型互斥：传了具体时刻却选了语义型，说明调用方预期与实际不符，直接拒绝而不是静默忽略
		if (startTime != null || endTime != null) {
			throw new IllegalArgumentException(
					"range=" + type.name() + " 时不应再传 startTime / endTime，自定义区间请使用 range=CUSTOM");
		}

		return InstantRange.of(now.minus(type.getDuration()), now);
	}

	private static void assertWithinMaxSpan(InstantRange range) {
		if (range.duration().compareTo(MAX_SPAN) > 0) {
			throw new IllegalArgumentException(
					"查询跨度不能超过 " + MAX_SPAN.toDays() + " 天，当前为 " + range.duration().toDays() + " 天");
		}
	}

}
