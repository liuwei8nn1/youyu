package com.youyu.common.model;

import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.time.Instant;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.enums.TimeRangeType;
import com.youyu.common.i18n.I18N;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.springframework.context.support.StaticMessageSource;

import java.util.Locale;

/**
 * {@link TimeRangeQuery} 解析规则测试
 * <p>
 * 重点验证三件事：语义型由服务端推算、绝对型必须显式、两类参数不可混用。
 */
public class TimeRangeQueryTest {

	private static final Instant NOW = Instant.parse("2026-11-23T02:00:00Z");

	/**
	 * 纯 POJO 测试没有 Spring 容器：不初始化 I18N 的话，参数校验里的
	 * {@code I18N.msg()} 会先抛 IllegalStateException，断言看到的是环境错误而不是业务错误
	 */
	@Before
	public void initI18n() {
		StaticMessageSource source = new StaticMessageSource();
		source.addMessage(BaseI18nKey.RANGE_START_BEFORE_END, Locale.SIMPLIFIED_CHINESE,
				"区间起点必须早于终点：{0} / {1}");
		source.addMessage(BaseI18nKey.RANGE_CUSTOM_REQUIRES_BOUNDS, Locale.SIMPLIFIED_CHINESE,
				"range=CUSTOM 时必须同时提供 startTime 与 endTime");
		I18N.messageSource = source;
		I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
	}

	@After
	public void clearI18n() {
		I18N.messageSource = null;
	}

	private static TimeRangeQuery range(TimeRangeType type) {
		TimeRangeQuery query = new TimeRangeQuery();
		query.setRange(type);
		return query;
	}

	// ========== 语义型：服务端按 now 往前推算 ==========

	@Test
	public void noRange_defaultsToLast7Days() {
		InstantRange range = new TimeRangeQuery().resolve(NOW);

		assertEquals(NOW.minus(Duration.ofDays(7)), range.start());
		assertEquals(NOW, range.end());
	}

	@Test
	public void last1Day_is24HoursBeforeNow() {
		InstantRange range = range(TimeRangeType.LAST_1_DAY).resolve(NOW);

		assertEquals(Instant.parse("2026-11-22T02:00:00Z"), range.start());
		assertEquals(NOW, range.end());
		assertEquals(Duration.ofDays(1), range.duration());
	}

	@Test
	public void last1Hour_isHourBeforeNow() {
		InstantRange range = range(TimeRangeType.LAST_1_HOUR).resolve(NOW);

		assertEquals(Instant.parse("2026-11-23T01:00:00Z"), range.start());
		assertEquals(Duration.ofHours(1), range.duration());
	}

	@Test
	public void last30Days_durationIsExact() {
		InstantRange range = range(TimeRangeType.LAST_30_DAYS).resolve(NOW);

		assertEquals(Duration.ofDays(30), range.duration());
		assertEquals(Instant.parse("2026-10-24T02:00:00Z"), range.start());
	}

	// ========== 绝对型：必须显式给端点 ==========

	@Test
	public void custom_usesGivenEndpoints() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2026-11-01T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		InstantRange result = query.resolve(NOW);

		assertEquals(Instant.parse("2026-11-01T00:00:00Z"), result.start());
		assertEquals(Instant.parse("2026-11-15T00:00:00Z"), result.end());
	}

	@Test
	public void custom_missingEndpoint_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2026-11-01T00:00:00Z"));

		ClientFaultException expected = assertThrows(ClientFaultException.class, () -> query.resolve(NOW));
		assertEquals(I18N.resolve(BaseI18nKey.RANGE_CUSTOM_REQUIRES_BOUNDS), expected.getMessage());
	}

	@Test
	public void custom_startNotBeforeEnd_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2026-11-15T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		ClientFaultException expected = assertThrows(ClientFaultException.class, () -> query.resolve(NOW));
		// 文案在抛出时已按参数渲染，这里只钉「用的是哪条文案」+ 参数确实被替换
		assertTrue(expected.getMessage().startsWith("区间起点必须早于终点："));
		assertTrue(expected.getMessage().contains("2026-11-15T00:00:00Z"));
	}

	@Test
	public void custom_spanOver366Days_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2020-01-01T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		ClientFaultException expected = assertThrows(ClientFaultException.class, () -> query.resolve(NOW));
		assertEquals(I18N.resolve(BaseI18nKey.RANGE_SPAN_EXCEEDED), expected.getMessage());
	}

	@Test
	public void custom_exactly366Days_isAllowed() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(NOW.minus(TimeRangeQuery.MAX_SPAN));
		query.setEndTime(NOW);

		assertEquals(TimeRangeQuery.MAX_SPAN, query.resolve(NOW).duration());
	}

	// ========== 两类参数互斥 ==========

	@Test
	public void durationTypeWithEndpoints_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.LAST_7_DAYS);
		query.setStartTime(Instant.parse("2026-11-01T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		ClientFaultException expected = assertThrows(ClientFaultException.class, () -> query.resolve(NOW));
		assertEquals(I18N.resolve(BaseI18nKey.RANGE_ABSOLUTE_CONFLICTS_WITH_TYPE), expected.getMessage());
	}

	// ========== 区间语义：左闭右开 ==========

	@Test
	public void contains_isLeftClosedRightOpen() {
		InstantRange range = InstantRange.of(Instant.parse("2026-11-22T00:00:00Z"),
				Instant.parse("2026-11-23T00:00:00Z"));

		assertTrue(range.contains(Instant.parse("2026-11-22T00:00:00Z")));
		assertTrue(range.contains(Instant.parse("2026-11-22T23:59:59.999Z")));
		assertFalse(range.contains(Instant.parse("2026-11-23T00:00:00Z")));
		assertFalse(range.contains(Instant.parse("2026-11-21T23:59:59.999Z")));
	}

	@Test
	public void contains_nullIsFalse() {
		InstantRange range = InstantRange.of(Instant.parse("2026-11-22T00:00:00Z"),
				Instant.parse("2026-11-23T00:00:00Z"));

		assertFalse(range.contains(null));
	}

}
