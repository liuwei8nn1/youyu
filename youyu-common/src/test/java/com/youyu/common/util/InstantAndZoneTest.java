package com.youyu.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.Map;
import java.util.TimeZone;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Instant 与时区关系 —— 学习用单测
 * <p>
 * 三条主线：
 * <ol>
 *     <li>{@link Instant} 是时间轴上的绝对时刻，与 JVM 时区、数据库时区都无关</li>
 *     <li>想得到"墙钟时间"（几点几分），必须显式提供 {@link ZoneId}，没有任何隐式默认</li>
 *     <li>{@code DATETIME} 列本身不携带时区，往返一致的前提是"读写用同一个 zone"</li>
 * </ol>
 * <p>
 * 每个用例都会把 JVM 默认时区切到目标时区再断言，用来证明"结果不随时区漂移"。
 *
 * @author youyu
 */
public class InstantAndZoneTest {

	/** 用例执行前保存原始默认时区，结束后还原，避免污染其他测试 */
	private TimeZone originalZone;

	@Before
	public void setUp() {
		originalZone = TimeZone.getDefault();
		setDefaultZone("Asia/Shanghai");
	}

	@After
	public void tearDown() {
		TimeZone.setDefault(originalZone);
	}

	private static void setDefaultZone(String zoneId) {
		TimeZone.setDefault(TimeZone.getTimeZone(zoneId));
	}

	// ==================== 1. Instant 没有时区 ====================

	/**
	 * Instant.toString() 永远输出 UTC（带 Z），换默认时区也不变。
	 */
	@Test
	public void instant_toString_isAlwaysUtc() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");

		setDefaultZone("Asia/Shanghai");
		assertEquals("2026-07-28T02:00:00Z", instant.toString());

		setDefaultZone("America/New_York");
		assertEquals("2026-07-28T02:00:00Z", instant.toString());
	}

	/**
	 * java.util.Date 的底层就是同一个"点"（epoch 毫秒），
	 * 让人糊涂的不是它的值，而是它的 toString()/getHours() 偷偷用了 JVM 默认时区。
	 */
	@Test
	public void date_and_instant_areTheSamePoint() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");
		Date date = Date.from(instant);

		assertEquals(instant, date.toInstant());
		assertEquals(instant.toEpochMilli(), date.getTime());
	}

	/**
	 * 同一个物理时刻：Date 转文本会跟着 JVM 时区漂，Instant.toString() 不漂。
	 */
	@Test
	public void dateToText_dependsOnJvmZone_instantDoesNot() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");
		Date date = Date.from(instant);

		setDefaultZone("Asia/Shanghai");
		assertEquals("10:00", new SimpleDateFormat("HH:mm").format(date));

		setDefaultZone("America/New_York");
		assertEquals("22:00", new SimpleDateFormat("HH:mm").format(date));

		assertEquals("2026-07-28T02:00:00Z", instant.toString());
	}

	// ==================== 2. 看墙钟时间必须给 ZoneId ====================

	/**
	 * Instant 没有 getHour()/getDayOfMonth() 这类日历字段，
	 * 只能先 attach 一个 ZoneId 变成 ZonedDateTime 才能取。
	 */
	@Test
	public void instant_hasNoClockFields_mustAttachZone() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");

		assertEquals(10, instant.atZone(ZoneId.of("Asia/Shanghai")).getHour());
		assertEquals(11, instant.atZone(ZoneId.of("Asia/Tokyo")).getHour());

		ZonedDateTime newYork = instant.atZone(ZoneId.of("America/New_York"));
		assertEquals(22, newYork.getHour());
		assertEquals(27, newYork.getDayOfMonth());
	}

	/**
	 * 反向：墙钟时间 + 时区才能还原成 Instant。
	 * 同一个 10:00，配上不同时区就是两个不同的物理时刻。
	 */
	@Test
	public void localDateTime_plusZone_becomesInstant() {
		LocalDateTime wallClock = LocalDateTime.of(2026, 7, 28, 10, 0);

		Instant shanghai = wallClock.atZone(ZoneId.of("Asia/Shanghai")).toInstant();
		Instant tokyo = wallClock.atZone(ZoneId.of("Asia/Tokyo")).toInstant();

		assertEquals(Instant.parse("2026-07-28T02:00:00Z"), shanghai);
		assertEquals(Instant.parse("2026-07-28T01:00:00Z"), tokyo);
		assertEquals(3600L, Duration.between(tokyo, shanghai).getSeconds());
	}

	// ==================== 3. 接口入参格式 ====================

	/**
	 * 带偏移量的 ISO-8601 字符串能落到唯一时刻，+08:00 与 -04:00 可以表达同一个 Instant。
	 */
	@Test
	public void offsetString_parsesToTheSameInstant() {
		Instant expected = Instant.parse("2026-07-28T02:00:00Z");

		assertEquals(expected, OffsetDateTime.parse("2026-07-28T10:00:00+08:00").toInstant());
		assertEquals(expected, OffsetDateTime.parse("2026-07-27T22:00:00-04:00").toInstant());
	}

	/**
	 * 裸时间串（不带 Z 或 ±hh:mm）不能被当成 Instant —— 它定位不到时间轴上的点。
	 */
	@Test
	public void naiveString_carriesNoZone_soItIsNotAnInstant() {
		try {
			Instant.parse("2026-07-28 10:00:00");
			fail("裸时间串不应该能解析成 Instant");
		} catch (DateTimeParseException expected) {
			// 期望如此：缺时区信息的字符串无法定位到唯一时刻
		}

		// 同一个裸墙钟时间，配上不同时区就是两个不同的时刻
		LocalDateTime naive = LocalDateTime.parse("2026-07-28T10:00:00");
		assertNotEquals(
				naive.atZone(ZoneId.of("Asia/Shanghai")).toInstant(),
				naive.atZone(ZoneId.of("Asia/Tokyo")).toInstant());
	}

	// ==================== 4. 时长与比较 ====================

	/**
	 * 时长用 Duration 表达，与任何时区无关。
	 * 订单支付超时、活动倒计时都应该基于 Instant + Duration。
	 */
	@Test
	public void duration_isZoneIndependent() {
		Instant start = Instant.parse("2026-07-28T02:00:00Z");
		Instant expire = start.plus(Duration.ofMinutes(30));

		assertEquals(1800L, Duration.between(start, expire).getSeconds());
		assertTrue(expire.isAfter(start));
		assertFalse(Instant.parse("2026-07-28T02:29:00Z").isAfter(expire));
	}

	// ==================== 5. "今天"是时区概念 ====================

	/**
	 * 同一个 Instant，在 UTC 是 28 号，在上海已经是 29 号。
	 * 所以"今日订单"这类查询必须先按用户时区算出 [start, end) 再转 Instant 查库。
	 */
	@Test
	public void sameDay_mustBeJudgedInAZone() {
		Instant instant = Instant.parse("2026-07-28T16:30:00Z");

		assertEquals(28, instant.atZone(ZoneId.of("UTC")).getDayOfMonth());
		assertEquals(29, instant.atZone(ZoneId.of("Asia/Shanghai")).getDayOfMonth());
	}

	// ==================== 6. 夏令时（DST）的两个陷阱 ====================

	/**
	 * DST 空洞：2026-03-08 02:00 美东跳 1 小时，02:30 这个墙钟时间根本不存在，会被顺延到 03:30。
	 * 这正是"把 Instant 落在带 DST 的时区里"会出事的根因。
	 */
	@Test
	public void dstGap_wallClockDoesNotExist() {
		ZonedDateTime zdt = LocalDateTime.of(2026, 3, 8, 2, 30)
				.atZone(ZoneId.of("America/New_York"));

		assertEquals(3, zdt.getHour());
		assertEquals(30, zdt.getMinute());
	}

	/**
	 * DST 重叠：2026-11-01 02:00 回拨到 01:00，01:30 出现两次，默认取前一次（EDT，-04:00）。
	 * 墙钟时间不唯一 —— 所以 DATETIME 里存"某个 DST 时区的墙钟"是有歧义的，存 UTC 则永远唯一。
	 */
	@Test
	public void dstOverlap_isAmbiguous() {
		ZonedDateTime zdt = LocalDateTime.of(2026, 11, 1, 1, 30)
				.atZone(ZoneId.of("America/New_York"));

		assertEquals(ZoneOffset.ofHours(-4), zdt.getOffset());
	}

	// ==================== 7. 数据库往返 ====================

	/**
	 * DATETIME 列不携带时区，本质是"墙钟数字"。
	 * 写入/读出必须用同一个 zone，否则静默差若干小时，且不会报任何错。
	 */
	@Test
	public void datetimeRoundTrip_mustPinTheSameZone() {
		Instant businessTime = Instant.parse("2026-07-28T02:00:00Z");
		ZoneId utc = ZoneId.of("UTC");

		// 写入：Instant → UTC 墙钟 → DATETIME 列
		LocalDateTime stored = businessTime.atZone(utc).toLocalDateTime();
		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0), stored);

		// 读出：同一个 zone 还原，完全一致
		assertEquals(businessTime, stored.atZone(utc).toInstant());

		// 若有人换 +8 去解读同一条记录 → 差 8 小时，数据库不会报错
		assertEquals(8 * 3600L, Duration.between(
				stored.atZone(ZoneId.of("Asia/Shanghai")).toInstant(),
				businessTime).getSeconds());
	}

	/**
	 * 精度陷阱：Instant 精确到纳秒，DATETIME(0) 只到秒。
	 * 往返会丢精度 —— 需要毫秒就用 DATETIME(3)，需要微秒用 DATETIME(6)。
	 */
	@Test
	public void nanosecondPrecision_isLostByDatetime0() {
		Instant businessTime = Instant.parse("2026-07-28T02:00:00.123456789Z");

		LocalDateTime stored = businessTime.truncatedTo(ChronoUnit.SECONDS)
				.atZone(ZoneId.of("UTC")).toLocalDateTime();

		assertEquals(LocalDateTime.of(2026, 7, 28, 2, 0, 0), stored);
		assertNotEquals(businessTime, stored.atZone(ZoneId.of("UTC")).toInstant());
	}

	// ==================== 8. 序列化格式 ====================

	/**
	 * Instant 走 Jackson 默认输出 ISO-8601 UTC 字符串（带 Z），
	 * 前端拿到后按本地时区渲染即可，服务端不需要为每个用户格式化。
	 */
	@Test
	public void json_instantIsIsoUtc() {
		Instant instant = Instant.parse("2026-07-28T02:00:00Z");

		String json = JacksonJsonUtil.toJson(Map.of("createTime", instant));

		assertEquals("{\"createTime\":\"2026-07-28T02:00:00Z\"}", json);
	}
}
