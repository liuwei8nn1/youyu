package com.youyu.common.util;

import static org.junit.Assert.assertEquals;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.youyu.common.model.Result;
import org.junit.Test;

/**
 * {@link JsonUtil}（FastJSON2）与 {@link JacksonJsonUtil}（Jackson 3）的格式对齐验证。
 * <p>
 * 背景：项目中 HTTP 响应与 MQ 消息都走 Jackson 3，{@link JsonUtil} 负责协议/安全层的序列化。
 * 两个工具类若对同一类型输出不同字符串，同一条数据经不同通道流转就会格式漂移，且不报任何错。
 * 本测试把「一致」固化成断言，任何一边升级导致格式变化都会立即失败。
 * <p>
 * 对齐规则见 {@link JsonUtil#registerIsoTimeWriters()}。
 */
public class JsonFormatAlignmentTest {

	/**
	 * 覆盖所有 java.time 类型 + 已废弃但仍在用的 Date
	 */
	public static class TimeBean {

		public LocalDateTime localDateTime;

		public LocalDate localDate;

		public LocalTime localTime;

		public Instant instant;

		public Date date;

		public OffsetDateTime offsetDateTime;

		public ZonedDateTime zonedDateTime;

		public Duration duration;

	}

	private static TimeBean sample() {
		TimeBean bean = new TimeBean();
		bean.localDateTime = LocalDateTime.of(2026, 7, 28, 10, 30, 0);
		bean.localDate = LocalDate.of(2026, 7, 28);
		bean.localTime = LocalTime.of(10, 30, 0);
		bean.instant = Instant.parse("2026-07-28T02:00:00Z");
		bean.date = Date.from(bean.instant);
		bean.offsetDateTime = OffsetDateTime.parse("2026-07-28T10:00:00+08:00");
		bean.zonedDateTime = ZonedDateTime.parse("2026-07-28T10:00:00+08:00[Asia/Shanghai]");
		bean.duration = Duration.ofMinutes(30);
		return bean;
	}

	// ========== 整体一致 ==========

	@Test
	public void allTimeTypes_outputIdenticalJson() {
		String fastjson = JsonUtil.toJson(sample());
		String jackson = JacksonJsonUtil.toJson(sample());
		assertEquals(jackson, fastjson);
	}

	// ========== 逐类型兜底断言（整体比较失败时能快速定位） ==========

	@Test
	public void localDateTime_secondsAlwaysRendered() {
		LocalDateTime time = LocalDateTime.of(2026, 7, 28, 10, 30, 0);
		// 秒为 0 时 LocalDateTime.toString() 会省略成 10:30，Jackson 固定输出 10:30:00
		assertEquals("\"2026-07-28T10:30:00\"", JsonUtil.toJson(time));
		assertEquals(JacksonJsonUtil.toJson(time), JsonUtil.toJson(time));
	}

	@Test
	public void date_outputsUtcNotJvmWallClock() {
		Date date = Date.from(Instant.parse("2026-07-28T02:00:00Z"));
		// FastJSON2 默认会按 JVM 时区输出 "2026-07-28 10:00:00"，与 Jackson 的 UTC 瞬时值差一个时区
		assertEquals("\"2026-07-28T02:00:00.000Z\"", JsonUtil.toJson(date));
		// 毫秒必须固定 3 位，否则与 Jackson 对不齐
		assertEquals("\"2026-07-28T02:00:00.500Z\"",
				JsonUtil.toJson(Date.from(Instant.parse("2026-07-28T02:00:00.500Z"))));
	}

	@Test
	public void zonedDateTime_outputsOffsetNotZoneName() {
		ZonedDateTime zoned = ZonedDateTime.parse("2026-07-28T10:00:00+08:00[Asia/Shanghai]");
		// FastJSON2 默认带 [Asia/Shanghai]，Jackson 输出偏移量
		assertEquals("\"2026-07-28T10:00:00+08:00\"", JsonUtil.toJson(zoned));
		assertEquals(JacksonJsonUtil.toJson(zoned), JsonUtil.toJson(zoned));
	}

	@Test
	public void precisionVariants_identical() {
		LocalDateTime milli = LocalDateTime.of(2026, 7, 28, 10, 30, 0, 123_000_000);
		LocalDateTime nano = LocalDateTime.of(2026, 7, 28, 10, 30, 0, 123_456_789);
		assertEquals("\"2026-07-28T10:30:00.123\"", JsonUtil.toJson(milli));
		assertEquals("\"2026-07-28T10:30:00.123456789\"", JsonUtil.toJson(nano));
		assertEquals(JacksonJsonUtil.toJson(milli), JsonUtil.toJson(milli));
		assertEquals(JacksonJsonUtil.toJson(nano), JsonUtil.toJson(nano));
	}

	@Test
	public void collectionAndMapElements_identical() {
		List<Date> dates = List.of(Date.from(Instant.parse("2026-07-28T02:00:00Z")));
		Map<String, LocalDateTime> map = Map.of("t", LocalDateTime.of(2026, 7, 28, 10, 30, 0));
		assertEquals(JacksonJsonUtil.toJson(dates), JsonUtil.toJson(dates));
		assertEquals(JacksonJsonUtil.toJson(map), JsonUtil.toJson(map));
	}

	// ========== 往返：格式改了，反序列化必须还能读回原值 ==========

	@Test
	public void roundTrip_preservesValues() {
		TimeBean original = sample();
		TimeBean back = JsonUtil.fromJson(JsonUtil.toJson(original), TimeBean.class);

		assertEquals(original.localDateTime, back.localDateTime);
		assertEquals(original.localDate, back.localDate);
		assertEquals(original.localTime, back.localTime);
		assertEquals(original.instant, back.instant);
		assertEquals(original.date.toInstant(), back.date.toInstant());
		assertEquals(original.offsetDateTime.toInstant(), back.offsetDateTime.toInstant());
		// ZonedDateTime 往返后时区名会退化为偏移量，比较时刻而非区域
		assertEquals(original.zonedDateTime.toInstant(), back.zonedDateTime.toInstant());
		assertEquals(original.duration, back.duration);
	}

	@Test
	public void legacySpaceSeparatedString_stillParsable() {
		// FastJSON2 读取侧仍兼容旧的 "yyyy-MM-dd HH:mm:ss" 写法，历史数据/第三方输入不受影响
		TimeBean bean = JsonUtil.fromJson("{\"localDateTime\":\"2026-07-28 10:30:00\"}", TimeBean.class);
		assertEquals(LocalDateTime.of(2026, 7, 28, 10, 30, 0), bean.localDateTime);
	}

	// ========== 错误响应体：无时间字段，输出必须完全不变 ==========

	@Test
	public void resultError_outputIdentical_noTimeField() {
		// Result 只有 code/message/data/ext/rootTraceId，不含任何时间字段。
		// 过滤器/网关的错误响应都走它，因此改动前后字段值完全一致，签名、摘要不受影响。
		Result<Void> result = Result.error("SYS_ERROR", "服务器错误");
		assertSameJson(result);
	}

	@Test
	public void resultErrorWithExt_outputIdentical() {
		// 限流响应会 setExt(clientIp / userId)，仍是 String，同样不含时间字段
		Result<Object> result = Result.error("TOO_MANY_REQUESTS", "请求过于频繁").setExt("203.0.113.7");
		assertSameJson(result);
	}

	/**
	 * 断言两个库对该对象的 JSON 内容一致。
	 * <p>
	 * 比较的是节点而非原始字符串：两个库的字段排列顺序历来不同（Jackson 按声明顺序，
	 * FastJSON2 按字母序），这是既有事实、与本次格式对齐无关；JSON 对象字段无序，
	 * 前端 {@code JSON.parse} 后无差异。真正的差异只可能出现在「值」上。
	 */
	private static void assertSameJson(Object value) {
		assertEquals(
				JacksonJsonUtil.parseObjectNode(JacksonJsonUtil.toJson(value)),
				JacksonJsonUtil.parseObjectNode(JsonUtil.toJson(value)));
	}

}
