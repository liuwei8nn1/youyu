package com.youyu.ai.infrastructure.external.adapter.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.Embedding;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EmbeddingClientRegistryTest {

    @Test
    @DisplayName("按 index 还原顺序：乱序返回也能对齐到请求顺序")
    void ordersByIndex() {
        float[] first = vector(1f);
        float[] second = vector(2f);
        List<float[]> ordered = EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(second, 1), new Embedding(first, 0)), 2);
        assertEquals(2, ordered.size());
        assertArrayEquals(first, ordered.get(0));
        assertArrayEquals(second, ordered.get(1));
    }

    @Test
    @DisplayName("index 缺失 / 重复 / 越界 / 向量维度不对都直接拒绝，避免向量错位")
    void rejectsInvalidIndexesAndDimensions() {
        float[] ok = vector(1f);
        assertThrows(IllegalStateException.class, () -> EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(ok, null)), 1));
        assertThrows(IllegalStateException.class, () -> EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(ok, 0), new Embedding(ok, 0)), 2));
        assertThrows(IllegalStateException.class, () -> EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(ok, 2)), 2));
        assertThrows(IllegalStateException.class, () -> EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(ok, 1)), 2));
        assertThrows(IllegalStateException.class, () -> EmbeddingClientRegistry.orderedVectors(
                List.of(new Embedding(new float[16], 0)), 1));
    }

    private static float[] vector(float value) {
        float[] v = new float[1024];
        v[0] = value;
        return v;
    }
}
