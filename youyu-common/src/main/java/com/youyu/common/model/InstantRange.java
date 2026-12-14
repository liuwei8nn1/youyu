package com.youyu.common.model;

import com.youyu.common.constant.BaseI18nKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import com.youyu.common.exception.ClientFaultException;

/**
 * 时间区间值对象，语义为 <b>左闭右开</b> {@code [start, end)}
 * <p>
 * 为什么是半开区间而不是 {@code BETWEEN a AND b}：闭合区间在精度高于秒时必然漏数据
 * （{@code 23:59:59.500} 落在 {@code '23:59:59'} 之外），而半开区间无论精度如何都不会重叠、不会遗漏。
 * SQL 侧对应写法是 {@code time >= start AND time < end}。
 * <p>
 * 用 {@link Instant} 表示端点：区间端点是一个绝对时刻，不应携带「几点」这种需要时区才能解读的信息。
 * 把 {@code Instant} 格式化成「几点」是展示层的事。
 * <p>
 * 本类不可变，构造即完成校验，可作为方法参数安全传递。
 */
public record InstantRange(Instant start, Instant end) {

	/**
	 * 紧凑构造器：校验端点非空且有序
	 *
	 * @throws IllegalArgumentException 起点不早于终点时抛出
	 */
	public InstantRange {
		Objects.requireNonNull(start, "区间起点不能为空");
		Objects.requireNonNull(end, "区间终点不能为空");
		if (!start.isBefore(end)) {
			throw ClientFaultException.of(BaseI18nKey.RANGE_START_BEFORE_END,  start,  end);
		}
	}

	/**
	 * 创建区间
	 *
	 * @param start 起点（含）
	 * @param end 终点（不含）
	 * @return 时间区间
	 */
	public static InstantRange of(Instant start, Instant end) {
		return new InstantRange(start, end);
	}

	/**
	 * 判断某个时刻是否落在区间内
	 *
	 * @param instant 待判断的时刻
	 * @return 满足 {@code start <= instant < end} 时返回 true
	 */
	public boolean contains(Instant instant) {
		return instant != null && !instant.isBefore(start) && instant.isBefore(end);
	}

	/**
	 * 区间时长
	 *
	 * @return 物理时长，恒为正
	 */
	public Duration duration() {
		return Duration.between(start, end);
	}

}
