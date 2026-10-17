package com.youyu.framework.hotkey;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HotKeyDetectorTest {

	private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
	private final HotKeyDetector detector = new HotKeyDetector(meterRegistry, 1000);

	@Test
	void hitShortCircuit_returnsCachedValueWithoutTouchingSource() {
		AtomicInteger sourceCalls = new AtomicInteger();
		AtomicInteger writeCalls = new AtomicInteger();

		String result = detector.read("user:1", new HotKeyRule(5, 200), HotKeyStrategy.HIT_SHORT_CIRCUIT,
				() -> "cached",
				() -> {
					sourceCalls.incrementAndGet();
					return "db";
				},
				v -> writeCalls.incrementAndGet());

		assertEquals("cached", result);
		assertEquals(0, sourceCalls.get());
		assertEquals(0, writeCalls.get());
	}

	@Test
	void hitShortCircuit_missWritesCacheWhenHot() {
		AtomicReference<String> written = new AtomicReference<>();

		String result = detector.read("user:1", new HotKeyRule(5, 1), HotKeyStrategy.HIT_SHORT_CIRCUIT,
				() -> null,
				() -> "value",
				written::set);

		assertEquals("value", result);
		assertEquals("value", written.get());
	}

	@Test
	void recordAlways_countsOnCacheHit() {
		detector.read("user:1", new HotKeyRule(5, 1), HotKeyStrategy.RECORD_ALWAYS,
				() -> "cached", () -> "db", v -> {
				});

		// 命中缓存也 record，且阈值 1 首次即达阈值 → 触发一次发现事件
		assertEquals(1.0, discoveredCount());
	}

	@Test
	void hitShortCircuit_doesNotCountOnCacheHit() {
		detector.read("user:1", new HotKeyRule(5, 1), HotKeyStrategy.HIT_SHORT_CIRCUIT,
				() -> "cached", () -> "db", v -> {
				});

		// 命中缓存走短路，不 record → 无发现事件
		assertNull(discoveredCount());
	}

	@Test
	void selectiveCache_coldKeyBypassesCacheAndWrite() {
		AtomicInteger cacheCalls = new AtomicInteger();
		AtomicInteger writeCalls = new AtomicInteger();

		// 阈值很大，首次 record 达不到 → 冷 key，不查缓存、不写缓存，直接回源
		String result = detector.read("user:1", new HotKeyRule(5, 1000), HotKeyStrategy.SELECTIVE_CACHE,
				() -> {
					cacheCalls.incrementAndGet();
					return "cached";
				},
				() -> "db-value",
				v -> writeCalls.incrementAndGet());

		assertEquals("db-value", result);
		assertEquals(0, cacheCalls.get());
		assertEquals(0, writeCalls.get());
	}

	@Test
	void selectiveCache_hotKeyWritesCache() {
		AtomicReference<String> written = new AtomicReference<>();

		String result = detector.read("user:1", new HotKeyRule(5, 1), HotKeyStrategy.SELECTIVE_CACHE,
				() -> null,
				() -> "db-value",
				written::set);

		assertEquals("db-value", result);
		assertEquals("db-value", written.get());
	}

	private Double discoveredCount() {
		var counter = meterRegistry.find("hotkey.discovered.total")
				.tag("key.pattern", "user:{id}")
				.tag("window.seconds", "5")
				.counter();
		return counter == null ? null : counter.count();
	}
}