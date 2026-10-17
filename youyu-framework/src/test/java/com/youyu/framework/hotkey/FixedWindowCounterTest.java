package com.youyu.framework.hotkey;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FixedWindowCounterTest {

	private final AtomicLong now = new AtomicLong(0);

	@Test
	void shouldCountWithinSingleWindow() {
		FixedWindowCounter counter = new FixedWindowCounter(5, now::get);

		now.set(2_000);
		assertEquals(1, counter.incrementAndSum());
		assertEquals(2, counter.incrementAndSum());
		assertEquals(3, counter.incrementAndSum());
	}

	@Test
	void shouldWeightAcrossWindowBoundary() {
		FixedWindowCounter counter = new FixedWindowCounter(5, now::get);

		// 窗口 A（[0,5000)）内累计 180 次，未达阈值 200
		now.set(4_000);
		for (int i = 0; i < 180; i++) {
			counter.incrementAndSum();
		}

		// 进入窗口 B（[5000,10000)）的第 1 秒，prevWeight = 0.8
		now.set(6_000);
		long sum = 0;
		for (int i = 0; i < 80; i++) {
			sum = counter.incrementAndSum();
		}

		// 80 + (long)(180 * 0.8) = 224，跨边界持续热点不因窗口拆分而漏判
		assertEquals(224, sum);
		assertTrue(sum >= 200);
	}

	@Test
	void shouldCarryPreviousCountIntoNextWindow() {
		FixedWindowCounter counter = new FixedWindowCounter(5, now::get);

		// 窗口 A：累计 10 次
		now.set(1_000);
		for (int i = 0; i < 10; i++) {
			counter.incrementAndSum();
		}

		// 窗口 B 第 1 秒：prevCount=10 以 0.8 权重代入，count=1 → 1 + 8 = 9
		now.set(6_000);
		assertEquals(9, counter.incrementAndSum());
	}
}