package com.youyu.ai.infrastructure.external.adapter.knowledge;

import com.openai.core.JsonValue;
import com.openai.core.http.Headers;
import com.openai.errors.OpenAIServiceException;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeIngestProgress;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.external.adapter.chat.EmbeddingClientRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * embedding 适配器：批量被模型侧 400 拒绝时拆半重试；失败账本保留已消耗 token（不联网、不落库）。
 */
class KnowledgeEmbeddingAdapterTest {

    private EmbeddingClientRegistry registry;
    private AiCallRecordRepository callRecordRepository;
    private KnowledgeEmbeddingAdapter adapter;
    private AiModelConfig model;
    private AiProviderConfig provider;

    @BeforeEach
    void setUp() {
        registry = mock(EmbeddingClientRegistry.class);
        callRecordRepository = mock(AiCallRecordRepository.class);
        adapter = new KnowledgeEmbeddingAdapter();
        ReflectionTestUtils.setField(adapter, "embeddingClientRegistry", registry);
        ReflectionTestUtils.setField(adapter, "callRecordRepository", callRecordRepository);
        model = AiModelConfig.create(AiModelConfig.TYPE_EMBEDDING, 1L, "text-embedding-v3",
                "向量", true, 32000, 20, 10, false, 1000, 6, 2, 1024, 10, 0, null, 0, 100, "{}");
        model.attachProviderCode("dashscope");
        provider = AiProviderConfig.create("dashscope", "通义", "https://example.com",
                "key", true, 30000, 2, "CUSTOM", 0, "{}");
    }

    @Test
    @DisplayName("批量被 400 拒绝时自动拆半重试，成功后账本记总 token")
    void splitsBatchWhenRejected() {
        when(registry.embed(any(), any(), anyList(), anyLong())).thenAnswer(inv -> {
            List<String> texts = inv.getArgument(2);
            if (texts.size() > 1) {
                throw new RuntimeException(new BadRequestStub());
            }
            return new EmbeddingClientRegistry.EmbeddingBatchResult(List.of(vector()), 12);
        });
        List<AiKnowledgeChunk> chunks = chunks(2);

        adapter.embedForIngest(1L, 100L, chunks, model, provider, 2, 0, System.currentTimeMillis(), noopProgress());

        assertNotNull(chunks.get(0).getEmbeddingLiteral());
        assertNotNull(chunks.get(1).getEmbeddingLiteral());
        ArgumentCaptor<AiCallRecord> captor = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(callRecordRepository).save(captor.capture());
        AiCallRecord record = captor.getValue();
        assertTrue(record.isSuccess());
        assertEquals(24, record.getPromptTokens());
        assertEquals(24 * 10L * 10L, record.getCostMicros());
        assertEquals(KnowledgeErrorCode.SCENE_INGEST, record.getSceneCode());
    }

    @Test
    @DisplayName("整篇失败时账本保留前面已成功批次的 token 与成本")
    void failureLedgerKeepsConsumedTokens() {
        when(registry.embed(any(), any(), anyList(), anyLong()))
                .thenReturn(new EmbeddingClientRegistry.EmbeddingBatchResult(List.of(vector()), 15))
                .thenThrow(new RuntimeException("timeout"));
        List<AiKnowledgeChunk> chunks = chunks(2);

        KnowledgeProcessException ex = assertThrows(KnowledgeProcessException.class,
                () -> adapter.embedForIngest(1L, 100L, chunks, model, provider, 1, 0,
                        System.currentTimeMillis(), noopProgress()));
        assertEquals(KnowledgeErrorCode.EMBED_FAILED, ex.getErrorCode());

        ArgumentCaptor<AiCallRecord> captor = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(callRecordRepository).save(captor.capture());
        AiCallRecord record = captor.getValue();
        assertFalse(record.isSuccess());
        assertEquals(KnowledgeErrorCode.EMBED_FAILED, record.getErrorCode());
        assertEquals(15, record.getPromptTokens());
        assertEquals(15 * 10L * 10L, record.getCostMicros());
    }

    @Test
    @DisplayName("批次前回调返回 false（手动停止）：立即中止、不继续后续批次，账本保留已消耗 token")
    void stopsWhenProgressRejects() {
        when(registry.embed(any(), any(), anyList(), anyLong()))
                .thenReturn(new EmbeddingClientRegistry.EmbeddingBatchResult(List.of(vector()), 9));
        List<AiKnowledgeChunk> chunks = chunks(2);
        KnowledgeIngestProgress stopAfterFirst = new KnowledgeIngestProgress() {
            @Override
            public boolean beforeBatch(int processedChunks, int totalChunks) {
                return processedChunks == 0;
            }

            @Override
            public void afterBatch(int processedChunks, int totalChunks) {
            }
        };

        KnowledgeProcessException ex = assertThrows(KnowledgeProcessException.class,
                () -> adapter.embedForIngest(1L, 100L, chunks, model, provider, 1, 0,
                        System.currentTimeMillis(), stopAfterFirst));
        assertEquals(KnowledgeErrorCode.CANCELLED, ex.getErrorCode());
        assertNotNull(chunks.get(0).getEmbeddingLiteral());
        assertNull(chunks.get(1).getEmbeddingLiteral(), "停止后不应再向量化后续切片");

        ArgumentCaptor<AiCallRecord> captor = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(callRecordRepository).save(captor.capture());
        assertEquals(KnowledgeErrorCode.CANCELLED, captor.getValue().getErrorCode());
        assertEquals(9, captor.getValue().getPromptTokens());
    }

    private static KnowledgeIngestProgress noopProgress() {
        return new KnowledgeIngestProgress() {
            @Override
            public boolean beforeBatch(int processedChunks, int totalChunks) {
                return true;
            }

            @Override
            public void afterBatch(int processedChunks, int totalChunks) {
            }
        };
    }

    private static List<AiKnowledgeChunk> chunks(int count) {
        List<AiKnowledgeChunk> chunks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            chunks.add(AiKnowledgeChunk.draft(1L, i, "资料", "章节", "内容" + i));
        }
        return chunks;
    }

    private static float[] vector() {
        return new float[1024];
    }

    /** 模型侧 400 响应（OpenAIServiceException 子类），用于触发拆批逻辑 */
    private static final class BadRequestStub extends OpenAIServiceException {
        private BadRequestStub() {
            super("bad request", null);
        }

        @Override
        public int statusCode() {
            return 400;
        }

        @Override
        public Headers headers() {
            return null;
        }

        @Override
        public JsonValue body() {
            return null;
        }

        @Override
        public Optional<String> code() {
            return Optional.empty();
        }

        @Override
        public Optional<String> param() {
            return Optional.empty();
        }

        @Override
        public Optional<String> type() {
            return Optional.empty();
        }
    }
}
