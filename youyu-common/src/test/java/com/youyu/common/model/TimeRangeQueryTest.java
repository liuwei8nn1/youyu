package com.youyu.common.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.time.Duration;
import java.time.Instant;

import com.youyu.common.enums.TimeRangeType;

import org.junit.Test;

/**
 * {@link TimeRangeQuery} 解析规则测试
 * <p>
 * 重点验证三件事：语义型由服务端推算、绝对型必须显式、两类参数不可混用。
 */
public class TimeRangeQueryTest {

	private static final Instant NOW = Instant.parse("2026-11-23T02:00:00Z");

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

		try {
			query.resolve(NOW);
			fail("只给 startTime 应当被拒绝");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("startTime"));
		}
	}

	@Test
	public void custom_startNotBeforeEnd_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2026-11-15T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		try {
			query.resolve(NOW);
			fail("起点等于终点应当被拒绝");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("起点"));
		}
	}

	@Test
	public void custom_spanOver366Days_isRejected() {
		TimeRangeQuery query = range(TimeRangeType.CUSTOM);
		query.setStartTime(Instant.parse("2020-01-01T00:00:00Z"));
		query.setEndTime(Instant.parse("2026-11-15T00:00:00Z"));

		try {
			query.resolve(NOW);
			fail("超过最大跨度应当被拒绝");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("366"));
		}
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

		try {
			query.resolve(NOW);
			fail("语义型与绝对型不应同时出现");
		}
		catch (IllegalArgumentException expected) {
			assertTrue(expected.getMessage().contains("CUSTOM"));
		}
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
