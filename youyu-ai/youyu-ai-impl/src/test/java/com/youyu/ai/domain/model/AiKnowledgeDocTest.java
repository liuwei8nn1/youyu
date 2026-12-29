package com.youyu.ai.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiKnowledgeDocTest {

    @Test
    @DisplayName("stale：只有模型真正切换才算；当前未启用向量模型 / 从未成功处理都不算 stale")
    void staleOnlyWhenModelSwitched() {
        AiKnowledgeDoc doc = AiKnowledgeDoc.restore(1L, 1L, "标题", "f.md", "file-1", "md", 10L, "hash",
                AiKnowledgeDoc.STATUS_READY, 2, null, null, "dashscope:text-embedding-v3", "raw", "cfg",
                false, null, null, new KnowledgeChunkParams(400, 500, 60, 50), 0, 0, null, null);
        assertFalse(doc.isStale(null), "当前未启用向量模型是停用，不是切换");
        assertFalse(doc.isStale("dashscope:text-embedding-v3"));
        assertTrue(doc.isStale("siliconflow:BAAI/bge-m3"));

        AiKnowledgeDoc neverProcessed = AiKnowledgeDoc.restore(2L, 1L, "标题", "f.md", "file-2", "md", 10L, "hash",
                AiKnowledgeDoc.STATUS_FAILED, 0, "EMBED_FAILED", null, null, null, null,
                false, null, null, new KnowledgeChunkParams(400, 500, 60, 50), 0, 0, null, null);
        assertFalse(neverProcessed.isStale("dashscope:text-embedding-v3"));
    }
}
