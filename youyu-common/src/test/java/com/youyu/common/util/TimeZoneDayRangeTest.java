package com.youyu.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import org.junit.Test;

/**
 * 多时区「按天」区间换算 —— 验证 {@link DateUtil} 的跨时区区间方法
 * <p>
 * 核心结论：
 * <ol>
 *     <li>「昨天」是<b>某个时区里的日历天</b>，不是"24 小时前"</li>
 *     <li>区间一律左闭右开 {@code [start, end)}，SQL 用 {@code >= start AND < end}</li>
 *     <li>夏令时那天可能不是 24 小时，某些时区甚至不存在 00:00</li>
 *     <li>商户时区要存 IANA zone id（{@code Asia/Shanghai}），不能存 {@code -03:00} 这类固定偏移</li>
 * </ol>
 *
 * @author youyu
 */
public class TimeZoneDayRangeTest {

	private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

	/** 巴西圣保罗：UTC-3，2019 年起取消夏令时，全年固定 -03:00 */
	private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

	private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

	// ==================== 用户提的真实场景 ====================

	/**
	 * UTC+8 此刻是 11-23 10:00，商户在 UTC-3：
	 * 商户那边还是 22 号 23:00，所以他的"昨天"是 11-21，
	 * 对应 UTC+8 是 11-21 11:00 ~ 11-22 11:00（左闭右开）。
	 */
	@Test
	public void merchantYesterday_utcMinus3_mapsToShanghaiRange() {
		Instant now = ZonedDateTime.of(2026, 11, 23, 10, 0, 0, 0, SHANGHAI).toInstant();
		assertEquals(Instant.parse("2026-11-23T02:00:00Z"), now);

		// 商户本地此刻：2026-11-22 23:00（-03:00）—— 他那边还在 22 号
		ZonedDateTime merchantNow = now.atZone(SAO_PAULO);
		assertEquals(22, merchantNow.getDayOfMonth());
		assertEquals(23, merchantNow.getHour());

		Instant start = DateUtil.instantStartOfYesterday(now, SAO_PAULO);
		Instant end = DateUtil.instantEndOfYesterdayExclusive(now, SAO_PAULO);

		// 商户本地视角：[11-21 00:00, 11-22 00:00)
		assertEquals(LocalDateTime.of(2026, 11, 21, 0, 0), LocalDateTime.ofInstant(start, SAO_PAULO));
		assertEquals(LocalDateTime.of(2026, 11, 22, 0, 0), LocalDateTime.ofInstant(end, SAO_PAULO));

		// 折算成北京时间：11-21 11:00 ~ 11-22 11:00
		assertEquals(LocalDateTime.of(2026, 11, 21, 11, 0), LocalDateTime.ofInstant(start, SHANGHAI));
		assertEquals(LocalDateTime.of(2026, 11, 22, 11, 0), LocalDateTime.ofInstant(end, SHANGHAI));

		// 折算成 UTC —— 这才是真正传给 SQL 的两个参数
		assertEquals(Instant.parse("2026-11-21T03:00:00Z"), start);
		assertEquals(Instant.parse("2026-11-22T03:00:00Z"), end);

		// 昨天的终点 = 今天的起点，两个方法必须严丝合缝
		assertEquals(DateUtil.instantStartOfDay(LocalDate.of(2026, 11, 22), SAO_PAULO), end);
	}

	/**
	 * 常见错法：直接用「24 小时前」当昨天。
	 * 得到 11-22 10:00，而正确起点是 11-21 11:00 —— 差 23 小时，且随"现在几点"漂移。
	 */
	@Test
	public void naiveMinus24Hours_isNotYesterday() {
		Instant now = ZonedDateTime.of(2026, 11, 23, 10, 0, 0, 0, SHANGHAI).toInstant();

		Instant correctStart = DateUtil.instantStartOfYesterday(now, SAO_PAULO);
		Instant naiveStart = now.minus(Duration.ofDays(1));

		assertNotEquals(correctStart, naiveStart);
		assertEquals(23 * 3600L, Duration.between(correctStart, naiveStart).getSeconds());
	}

	// ==================== 夏令时相关 ====================

	/**
	 * 夏令时那天不是 24 小时：2026-03-08 美东只有 23 小时。
	 * 所以区间终点必须用「次日 00:00」，不能用「起点 + 24h」。
	 */
	@Test
	public void dstDay_is23Hours_endIsNextDayStart() {
		LocalDate day = LocalDate.of(2026, 3, 8);

		Instant start = DateUtil.instantStartOfDay(day, NEW_YORK);
		Instant end = DateUtil.instantEndOfDayExclusive(day, NEW_YORK);

		assertEquals(23, Duration.between(start, end).toHours());
		assertNotEquals(end, start.plus(Duration.ofHours(24)));
	}

	/**
	 * 某些时区在夏令时切换当天<b>不存在 00:00</b>：巴西 2018-11-04 零点直接跳到 01:00。
	 * 这正是必须用 {@code atStartOfDay(zone)} 而不能硬编码 00:00 的原因。
	 */
	@Test
	public void midnightMayNotExist_inSomeZones() {
		LocalDate day = LocalDate.of(2018, 11, 4);

		ZonedDateTime startOfDay = day.atStartOfDay(SAO_PAULO);
		assertEquals(1, startOfDay.getHour());
		assertEquals(0, startOfDay.getMinute());

		// 当天确实只有 23 小时
		Instant start = DateUtil.instantStartOfDay(day, SAO_PAULO);
		Instant end = DateUtil.instantEndOfDayExclusive(day, SAO_PAULO);
		assertEquals(23, Duration.between(start, end).toHours());
	}

	/**
	 * 固定偏移会丢掉夏令时规则：同样是"UTC-5"，夏天纽约实际是 -04:00。
	 * 所以商户时区必须存 IANA zone id，不能存 {@code -05:00}。
	 */
	@Test
	public void fixedOffset_losesDstRules() {
		Instant summer = Instant.parse("2026-07-01T12:00:00Z");

		assertEquals(7, summer.atZone(ZoneOffset.ofHours(-5)).getHour());
		assertEquals(8, summer.atZone(NEW_YORK).getHour());
	}

	// ==================== 区间边界 ====================

	/**
	 * 区间左闭右开：00:00:00 属于当天，不属于前一天。
	 */
	@Test
	public void range_isHalfOpen() {
		LocalDate day = LocalDate.of(2026, 11, 21);
		Instant start = DateUtil.instantStartOfDay(day, SAO_PAULO);
		Instant end = DateUtil.instantEndOfDayExclusive(day, SAO_PAULO);

		assertTrue(inRange(start, start, end));
		assertTrue(inRange(end.minusMillis(1), start, end));
		assertFalse(inRange(end, start, end));
		assertFalse(inRange(end.plusMillis(1), start, end));
	}

	/**
	 * 相邻两天的区间严丝合缝，不重不漏。
	 */
	@Test
	public void adjacentDays_doNotOverlapOrGap() {
		LocalDate day = LocalDate.of(2026, 11, 21);
		LocalDate next = day.plusDays(1);

		assertEquals(DateUtil.instantEndOfDayExclusive(day, SAO_PAULO),
				DateUtil.instantStartOfDay(next, SAO_PAULO));
	}

	// ==================== 时区 ID 校验 ====================

	/**
	 * 从库里读商户时区、或接收客户端传入时先校验，避免脏数据在业务计算时才炸。
	 * <p>
	 * 注意 {@code -03:00} 也能通过校验 —— 它是合法的 {@link ZoneOffset}，
	 * 但不携带夏令时规则。要求 IANA 时区时需额外排除偏移量。
	 */
	@Test
	public void isValidZone_rejectsGarbage() {
		assertTrue(DateUtil.isValidZone("Asia/Shanghai"));
		assertTrue(DateUtil.isValidZone("America/Sao_Paulo"));
		assertTrue(DateUtil.isValidZone("UTC"));

		assertFalse(DateUtil.isValidZone("Asia/Beijing"));
		assertFalse(DateUtil.isValidZone(""));
		assertFalse(DateUtil.isValidZone("   "));
		assertFalse(DateUtil.isValidZone(null));

		// 固定偏移能过校验，但不是 IANA 时区
		assertTrue(DateUtil.isValidZone("-03:00"));
		assertTrue(ZoneId.of("-03:00") instanceof ZoneOffset);
		assertFalse(ZoneId.of("America/Sao_Paulo") instanceof ZoneOffset);
	}

	/**
	 * 判定是否落在 {@code [start, end)} 内。生产代码建议收进 DateUtil。
	 */
	private static boolean inRange(Instant instant, Instant start, Instant end) {
		return !instant.isBefore(start) && instant.isBefore(end);
	}
}
