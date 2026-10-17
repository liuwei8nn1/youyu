package com.youyu.framework.hotkey;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HotKeyRuleTest {

	@Test
	void shouldRejectInvalidWindow() {
		assertThrows(IllegalArgumentException.class, () -> new HotKeyRule(0, 10));
		assertThrows(IllegalArgumentException.class, () -> new HotKeyRule(61, 10));
	}

	@Test
	void shouldRejectInvalidThreshold() {
		assertThrows(IllegalArgumentException.class, () -> new HotKeyRule(5, 0));
	}

	@Test
	void shouldCreateValidRule() {
		HotKeyRule rule = new HotKeyRule(5, 200);
		assertEquals(5, rule.windowSeconds());
		assertEquals(200, rule.threshold());
	}
}