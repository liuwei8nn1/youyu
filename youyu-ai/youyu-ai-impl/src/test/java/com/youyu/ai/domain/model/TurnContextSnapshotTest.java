package com.youyu.ai.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnContextSnapshotTest {

    @Test
    @DisplayName("快照序列化与解析：保留 productId 与检索范围 kbIds，空对象/非法 JSON 安全回落")
    void roundTripAndFallback() {
        TurnContextSnapshot snapshot = TurnContextSnapshot.of(888L, List.of(1L, 2L));
        String json = snapshot.toJson();
        assertTrue(json.contains("\"productId\":888"), json);
        assertTrue(json.contains("kbIds"), json);
        assertFalse(json.contains("\"empty\""), "isEmpty() 是业务判断方法，不能序列化进 JSON: " + json);

        TurnContextSnapshot parsed = TurnContextSnapshot.parse(json);
        assertEquals(888L, parsed.productId());
        assertEquals(List.of(1L, 2L), parsed.kbIds());

        assertTrue(TurnContextSnapshot.parse(null).isEmpty());
        assertTrue(TurnContextSnapshot.parse("  ").isEmpty());
        assertTrue(TurnContextSnapshot.parse("not-json").isEmpty());
        assertTrue(TurnContextSnapshot.parse("{}").isEmpty());

        // 仅商品上下文、未触发检索：kbIds 为空列表
        TurnContextSnapshot productOnly = TurnContextSnapshot.of(888L, List.of());
        assertEquals(888L, productOnly.productId());
        assertTrue(productOnly.kbIds().isEmpty());
        assertFalse(productOnly.isEmpty());

        assertTrue(TurnContextSnapshot.EMPTY.isEmpty());
    }
}
