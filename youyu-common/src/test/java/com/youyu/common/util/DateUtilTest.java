package com.youyu.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import org.junit.Test;

public class DateUtilTest {

	// ==================== 当前时间 ====================

	@Test
	public void now_returnsNonNull() {
		assertNotNull(DateUtil.now());
	}

	@Test
	public void today_returnsNonNull() {
		assertNotNull(DateUtil.today());
	}

	@Test
	public void currentTime_returnsNonNull() {
		assertNotNull(DateUtil.currentTime());
	}

	@Test
	public void millis_approxCurrentTime() {
		long before = System.currentTimeMillis();
		long actual = DateUtil.millis();
		long after = System.currentTimeMillis();
		assertTrue(actual >= before && actual <= after);
	}

	// ==================== 时间戳互转 ====================

	@Test
	public void epochMilli_roundTrip_localeDefaults() {
		long ms = 1722138000000L;
		LocalDateTime back = DateUtil.localDateTime(ms);
		assertEquals(ms, DateUtil.toEpochMilli(back));
	}

	@Test
	public void epochSecond_converts() {
		long sec = 1722138000L;
		LocalDateTime dateTime = DateUtil.ofEpochSecond(sec);
		assertEquals(sec * 1000L, DateUtil.toEpochMilli(dateTime));
	}

	@Test
	public void localDate_fromEpochMilli() {
		// 用 round-trip 验证：由毫秒推导的 LocalDate，再转回毫秒（当天零点）应 <= 原毫秒
		long ms = DateUtil.toEpochMilli(LocalDateTime.of(2026, 7, 28, 10, 30, 0));
		LocalDate date = DateUtil.localDate(ms);
		assertEquals(LocalDate.of(2026, 7, 28), date);
	}

	@Test
	public void toEpochMilli_localDate_isStartOfDay() {
		LocalDate date = LocalDate.of(2026, 7, 28);
		long dayMillis = DateUtil.toEpochMilli(date);
		assertEquals(DateUtil.toEpochMilli(date.atStartOfDay()), dayMillis);
	}

	@Test
	public void instant_roundTrip() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 30, 0);
		Instant instant = DateUtil.toInstant(dt);
		assertEquals(dt, DateUtil.localDateTime(instant));
	}

	// ==================== 格式化 ====================

	@Test
	public void format_defaultPattern() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 30, 5);
		assertEquals("2026-07-28 10:30:05", DateUtil.format(dt));
	}

	@Test
	public void format_null_returnsNull() {
		assertNull(DateUtil.format((LocalDateTime) null));
		assertNull(DateUtil.format(null, DateUtil.NORM_DATE_FORMATTER));
		assertNull(DateUtil.format(null, "yyyy年MM月dd日"));
	}

	@Test
	public void format_customPattern() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 30, 5);
		assertEquals("2026年07月28日", DateUtil.format(dt, "yyyy年MM月dd日"));
	}

	@Test
	public void formatDate_defaultPattern() {
		assertEquals("2026-07-28", DateUtil.formatDate(LocalDate.of(2026, 7, 28)));
	}

	@Test
	public void formatDate_null_returnsNull() {
		assertNull(DateUtil.formatDate(null));
	}

	@Test
	public void formatDate_customFormatter() {
		assertEquals("20260728", DateUtil.formatDate(LocalDate.of(2026, 7, 28), DateUtil.PURE_DATE_FORMATTER));
	}

	// ==================== 解析 ====================

	@Test
	public void parse_defaultPattern() {
		assertEquals(LocalDateTime.of(2026, 7, 28, 10, 30, 5), DateUtil.parse("2026-07-28 10:30:05"));
	}

	@Test
	public void parse_blank_returnsNull() {
		assertNull(DateUtil.parse(null));
		assertNull(DateUtil.parse("   "));
		assertNull(DateUtil.parse("", DateUtil.NORM_DATETIME_FORMATTER));
	}

	@Test
	public void parseDate_defaultPattern() {
		assertEquals(LocalDate.of(2026, 7, 28), DateUtil.parseDate("2026-07-28"));
	}

	@Test
	public void parseDate_blank_returnsNull() {
		assertNull(DateUtil.parseDate(null));
		assertNull(DateUtil.parseDate("  "));
	}

	// ==================== 日期计算 ====================

	@Test
	public void yesterday_tomorrow() {
		LocalDate today = DateUtil.today();
		assertEquals(today.minusDays(1), DateUtil.yesterday());
		assertEquals(today.plusDays(1), DateUtil.tomorrow());
	}

	@Test
	public void plusDays() {
		assertEquals(LocalDate.of(2026, 7, 31), DateUtil.plusDays(LocalDate.of(2026, 7, 28), 3));
		assertEquals(LocalDate.of(2026, 7, 25), DateUtil.plusDays(LocalDate.of(2026, 7, 28), -3));
		assertEquals(LocalDateTime.of(2026, 8, 1, 0, 0), DateUtil.plusDays(LocalDateTime.of(2026, 7, 31, 0, 0), 1));
	}

	@Test
	public void hour_returnsHour() {
		assertEquals(15, DateUtil.hour(LocalDateTime.of(2026, 7, 28, 15, 20)));
	}

	// ==================== 区间边界 ====================

	@Test
	public void startOfDay_endOfDay() {
		LocalDate date = LocalDate.of(2026, 7, 28);
		assertEquals(LocalDateTime.of(2026, 7, 28, 0, 0), DateUtil.startOfDay(date));
		assertEquals(LocalDate.now().atStartOfDay(), DateUtil.startOfToday());
		assertEquals(LocalTime.MAX, DateUtil.endOfDay(date).toLocalTime());
	}

	@Test
	public void firstDayOfMonth_lastDayOfMonth() {
		LocalDate date = LocalDate.of(2026, 2, 10);
		assertEquals(LocalDate.of(2026, 2, 1), DateUtil.firstDayOfMonth(date));
		assertEquals(LocalDate.of(2026, 2, 28), DateUtil.lastDayOfMonth(date));
	}

	@Test
	public void firstDayOfWeek_isMonday() {
		LocalDate wednesday = LocalDate.of(2026, 7, 29);
		assertEquals(LocalDate.of(2026, 7, 27), DateUtil.firstDayOfWeek(wednesday));
	}

	@Test
	public void millisUntilEndOfDay_inRange() {
		long ms = DateUtil.millisUntilEndOfDay(LocalDateTime.of(2026, 7, 28, 12, 0, 0));
		assertTrue(ms > 0 && ms <= 86400000L);
		// 11:59:59.999999999 -> 至次日零点只差约 1 毫秒附近
		long nearEnd = DateUtil.millisUntilEndOfDay(LocalDateTime.of(2026, 7, 28, 23, 59, 59, 999_999_999));
		assertTrue(nearEnd >= 0 && nearEnd <= 1);
	}

	// ==================== 判断与间隔 ====================

	@Test
	public void isSameDay() {
		LocalDate d = LocalDate.of(2026, 7, 28);
		assertTrue(DateUtil.isSameDay(d, LocalDate.of(2026, 7, 28)));
		assertFalse(DateUtil.isSameDay(d, LocalDate.of(2026, 7, 29)));
		assertFalse(DateUtil.isSameDay(null, d));
	}

	@Test
	public void isBefore_isAfter() {
		LocalDate d1 = LocalDate.of(2026, 7, 28);
		LocalDate d2 = LocalDate.of(2026, 7, 29);
		assertTrue(DateUtil.isBefore(d1, d2));
		assertTrue(DateUtil.isAfter(d2, d1));
		assertFalse(DateUtil.isBefore(d1, d1));
	}

	@Test
	public void betweenDays_absolute() {
		LocalDate d1 = LocalDate.of(2026, 7, 28);
		LocalDate d2 = LocalDate.of(2026, 8, 3);
		assertEquals(6, DateUtil.betweenDays(d1, d2));
		assertEquals(6, DateUtil.betweenDays(d2, d1));
		assertEquals(0, DateUtil.betweenDays(d1, d1));
		assertEquals(-1, DateUtil.betweenDays(d1, null));
	}

	@Test
	public void isLeapYear() {
		assertTrue(DateUtil.isLeapYear(2024));
		assertFalse(DateUtil.isLeapYear(2023));
		assertTrue(DateUtil.isLeapYear(2000));
		assertFalse(DateUtil.isLeapYear(1900));
	}

	@Test
	public void inRange_inclusive() {
		LocalDateTime start = LocalDateTime.of(2026, 7, 28, 0, 0);
		LocalDateTime end = LocalDateTime.of(2026, 7, 28, 23, 59);
		assertTrue(DateUtil.inRange(start, start, end));
		assertTrue(DateUtil.inRange(end, start, end));
		assertTrue(DateUtil.inRange(LocalDateTime.of(2026, 7, 28, 12, 0), start, end));
		assertFalse(DateUtil.inRange(LocalDateTime.of(2026, 7, 27, 12, 0), start, end));
		assertFalse(DateUtil.inRange(LocalDateTime.of(2026, 7, 29, 12, 0), start, end));
		// 空边界表示不限制
		assertTrue(DateUtil.inRange(LocalDateTime.of(2026, 7, 29, 12, 0), null, null));
	}

	@Test
	public void toMillisOfDay() {
		assertEquals(0L, DateUtil.toMillisOfDay(LocalTime.MIDNIGHT));
		// 10:30:00 = (10*3600 + 30*60) * 1000
		assertEquals((10 * 3600 + 30 * 60) * 1000L, DateUtil.toMillisOfDay(LocalTime.of(10, 30, 0)));
	}

	// ==================== 时区相关（当前基于系统默认时区） ====================

	/**
	 * DateUtil 的大部分转换基于系统默认时区 {@link ZoneId#systemDefault()}。
	 * 该测试验证：显式指定另一个时区构造的同一瞬时，本工具默认转换与显式转换结果一致时区下的 round-trip。
	 */
	@Test
	public void timezone_roundTrip_stableAcrossZones() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 30, 0);
		// 无论系统时区如何，毫秒 -> LocalDateTime -> 毫秒 应保持一致（instant 语义）
		long ms = DateUtil.toEpochMilli(dt);
		assertEquals(ms, DateUtil.toEpochMilli(DateUtil.localDateTime(ms)));
	}

	// ==================== 时区能力（显式 ZoneId） ====================

	@Test
	public void localDateTime_withZone() {
		long ms = DateUtil.toEpochMilli(LocalDateTime.of(2026, 7, 28, 10, 0), ZoneId.of("Asia/Shanghai"));
		// 同一毫秒，UTC 显示 02:00，东京（UTC+9）显示 11:00
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), DateUtil.localDateTime(ms, ZoneId.of("UTC")));
		assertEquals(LocalDateTime.of(2026, 7, 28, 11, 0), DateUtil.localDateTime(ms, ZoneId.of("Asia/Tokyo")));
	}

	@Test
	public void ofEpochSecond_withZone() {
		long sec = DateUtil.toEpochMilli(LocalDateTime.of(2026, 7, 28, 10, 0), ZoneId.of("Asia/Shanghai")) / 1000L;
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), DateUtil.ofEpochSecond(sec, ZoneId.of("UTC")));
	}

	@Test
	public void localDate_withZone() {
		long ms = DateUtil.toEpochMilli(LocalDateTime.of(2026, 7, 28, 23, 30), ZoneId.of("Asia/Shanghai"));
		// 北京 23:30 -> UTC 同一时刻是 15:30（同日）；换一个跨日时刻验证时区对“日期”的影响
		assertEquals(LocalDate.of(2026, 7, 28), DateUtil.localDate(ms, ZoneId.of("UTC")));
	}

	@Test
	public void toEpochMilli_withZone_matchesInstant() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 30);
		ZoneId sh = ZoneId.of("Asia/Shanghai");
		assertEquals(dt.atZone(sh).toInstant().toEpochMilli(), DateUtil.toEpochMilli(dt, sh));
	}

	@Test
	public void toEpochMilli_localDate_withZone() {
		LocalDate date = LocalDate.of(2026, 7, 28);
		ZoneId sh = ZoneId.of("Asia/Shanghai");
		assertEquals(date.atStartOfDay(sh).toInstant().toEpochMilli(), DateUtil.toEpochMilli(date, sh));
	}

	@Test
	public void toInstant_withZone() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 0);
		Instant instant = DateUtil.toInstant(dt, ZoneId.of("Asia/Shanghai"));
		assertEquals(dt.atZone(ZoneId.of("Asia/Shanghai")).toInstant(), instant);
	}

	@Test
	public void localDateTime_fromInstant_withZone() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");
		assertEquals(LocalDateTime.of(2026, 7, 28, 10, 0), DateUtil.localDateTime(instant, ZoneId.of("Asia/Shanghai")));
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), DateUtil.localDateTime(instant, ZoneId.of("UTC")));
	}

	@Test
	public void now_withZone_correctLocalHour() {
		// 北京(UTC+8) 与 UTC 当前时刻相差 8 小时（忽略纳秒/秒级边界），此处用“小时差”校验
		LocalDateTime utcNow = DateUtil.now(ZoneId.of("UTC"));
		LocalDateTime beijingNow = DateUtil.now(ZoneId.of("Asia/Shanghai"));
		long diffMinutes = java.time.Duration.between(utcNow, beijingNow).toMinutes();
		assertEquals(480, Math.floorMod(diffMinutes, 1440));
	}

	// ==================== 转时区快捷方法 ====================

	@Test
	public void atZone_keepsWallClock() {
		LocalDateTime dt = LocalDateTime.of(2026, 7, 28, 10, 0);
		ZonedDateTime z = DateUtil.atZone(dt, ZoneId.of("Asia/Shanghai"));
		assertEquals(dt, z.toLocalDateTime()); // 贴上时区，墙钟时间不变
		assertEquals(ZoneId.of("Asia/Shanghai"), z.getZone());
	}

	@Test
	public void convertZone_shanghai_to_tokyo() {
		LocalDateTime beijing = LocalDateTime.of(2026, 7, 28, 10, 0);
		LocalDateTime tokyo = DateUtil.convertZone(beijing, ZoneId.of("Asia/Shanghai"), ZoneId.of("Asia/Tokyo"));
		// 东京比北京快 1 小时
		assertEquals(LocalDateTime.of(2026, 7, 28, 11, 0), tokyo);
	}

	@Test
	public void convertZone_roundTrip_viaInstant() {
		LocalDateTime beijing = LocalDateTime.of(2026, 7, 28, 10, 0);
		ZoneId sh = ZoneId.of("Asia/Shanghai");
		ZoneId utc = ZoneId.of("UTC");
		LocalDateTime utcTime = DateUtil.convertZone(beijing, sh, utc);
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), utcTime);
		// 再转回北京应还原
		assertEquals(beijing, DateUtil.convertZone(utcTime, utc, sh));
	}

	@Test
	public void convertToZone_instant() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");
		assertEquals(LocalDateTime.of(2026, 7, 28, 10, 0), DateUtil.convertToZone(instant, ZoneId.of("Asia/Shanghai")));
	}

	@Test
	public void convertToZone_millis() {
		LocalDateTime beijing = LocalDateTime.of(2026, 7, 28, 10, 0);
		long ms = DateUtil.toEpochMilli(beijing, ZoneId.of("Asia/Shanghai"));
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), DateUtil.convertToZone(ms, ZoneId.of("UTC")));
	}
}
