package com.youyu.ai.application.service;

import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.infrastructure.external.adapter.knowledge.KnowledgeEmbeddingAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 检索核心编排（不连数据库 / 不联网）：词项通道解耦 embedding 模型、停用词过滤、降级原因码、最终注入裁剪。
 */
class KnowledgeRetrieverTest {

    private KnowledgeProperties properties;
    private AiKnowledgeChunkRepository chunkRepository;
    private ModelCatalog modelCatalog;
    private ProviderCatalog providerCatalog;
    private KnowledgeEmbeddingAdapter embeddingAdapter;
    private KnowledgeRetriever retriever;

    @BeforeEach
    void setUp() {
        properties = new KnowledgeProperties();
        chunkRepository = mock(AiKnowledgeChunkRepository.class);
        modelCatalog = mock(ModelCatalog.class);
        providerCatalog = mock(ProviderCatalog.class);
        embeddingAdapter = mock(KnowledgeEmbeddingAdapter.class);
        retriever = new KnowledgeRetriever();
        ReflectionTestUtils.setField(retriever, "properties", properties);
        ReflectionTestUtils.setField(retriever, "chunkRepository", chunkRepository);
        ReflectionTestUtils.setField(retriever, "modelCatalog", modelCatalog);
        ReflectionTestUtils.setField(retriever, "providerCatalog", providerCatalog);
        ReflectionTestUtils.setField(retriever, "embeddingAdapter", embeddingAdapter);
    }

    @Test
    @DisplayName("未启用 EMBEDDING 模型时词项通道仍正常检索（LEXICAL 不算降级，HYBRID 只降向量通道）")
    void lexicalWorksWithoutEmbeddingModel() {
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.empty());
        when(chunkRepository.tokenizeJieba("生鲜怎么退吗")).thenReturn("生鲜\n怎么\n退\n吗");
        KnowledgeChunkHit hit = hit(1L, 10L, "生鲜商品签收后七天内可以申请无理由退货。");
        when(chunkRepository.lexicalBm25Search("生鲜 退", null, 20)).thenReturn(List.of(hit));

        KnowledgeRetriever.SearchOutcome lexical = retriever.search("生鲜怎么退吗",
                KnowledgeRetriever.SearchMode.LEXICAL, null, null, null, null, null, null);
        assertEquals(List.of("生鲜", "退"), lexical.getQueryTokens(), "停用词「怎么 / 吗」应被过滤");
        assertTrue(lexical.isLexicalAvailable());
        assertNull(lexical.getLexicalError());
        assertFalse(lexical.isDegraded());
        assertNull(lexical.getVectorError(), "未请求向量通道不应产生向量错误");
        assertEquals(1, lexical.getLexicalHits().size());
        assertTrue(lexical.getFused().isEmpty(), "LEXICAL 模式不做 RRF 融合");

        KnowledgeRetriever.SearchOutcome hybrid = retriever.search("生鲜怎么退吗",
                KnowledgeRetriever.SearchMode.HYBRID, null, null, null, null, null, null);
        assertTrue(hybrid.isDegraded());
        assertFalse(hybrid.isVectorAvailable());
        assertEquals(KnowledgeRetriever.REASON_NO_EMBEDDING_MODEL, hybrid.getVectorError());
        assertEquals(1, hybrid.getLexicalHits().size(), "HYBRID 降级后仍应返回词项结果");
        assertEquals(1, hybrid.getFused().size());
        assertEquals(1, hybrid.getSelected().size(), "selected 为裁剪后的最终注入片段");
        verify(chunkRepository, org.mockito.Mockito.atLeastOnce()).lexicalBm25Search("生鲜 退", null, 20);
    }

    @Test
    @DisplayName("词项 SQL 失败：标记 lexicalError 并进降级，不抛出异常")
    void lexicalFailureIsReported() {
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.empty());
        when(chunkRepository.tokenizeJieba(anyString())).thenReturn("退货");
        when(chunkRepository.lexicalBm25Search(anyString(), isNull(), anyInt()))
                .thenThrow(new RuntimeException("db down"));

        KnowledgeRetriever.SearchOutcome outcome = retriever.search("退货",
                KnowledgeRetriever.SearchMode.LEXICAL, null, null, null, null, null, null);
        assertFalse(outcome.isLexicalAvailable());
        assertEquals(KnowledgeRetriever.REASON_LEXICAL_SEARCH_FAILED, outcome.getLexicalError());
        assertTrue(outcome.isDegraded());
        assertTrue(outcome.getLexicalHits().isEmpty());
        assertTrue(outcome.getSelected().isEmpty());
    }

    @Test
    @DisplayName("分词失败标记 LEXICAL_TOKENIZE_FAILED，向量 SQL 失败单独标记 VECTOR_SEARCH_FAILED")
    void tokenizeFailureIsReported() {
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.empty());
        when(chunkRepository.tokenizeJieba(anyString())).thenThrow(new RuntimeException("jieba down"));
        KnowledgeRetriever.SearchOutcome tokenizeFailed = retriever.search("退货",
                KnowledgeRetriever.SearchMode.HYBRID, null, null, null, null, null, null);
        assertEquals(KnowledgeRetriever.REASON_LEXICAL_TOKENIZE_FAILED, tokenizeFailed.getLexicalError());
        assertEquals(KnowledgeRetriever.REASON_NO_EMBEDDING_MODEL, tokenizeFailed.getVectorError());
        assertTrue(tokenizeFailed.isDegraded());
    }

    @Test
    @DisplayName("向量 SQL 失败标记 VECTOR_SEARCH_FAILED，HYBRID 退化为词项结果")
    void vectorSearchFailureIsReported() {
        AiModelConfig model = AiModelConfig.create(AiModelConfig.TYPE_EMBEDDING, "dashscope", "text-embedding-v3",
                "向量", true, 32000, 20, false, 1000, 6, 2, 1024, 2, null);
        AiProviderConfig provider = AiProviderConfig.create("dashscope", "通义", "https://example.com", "m",
                "key", true, true, 30000, 2, 1, 1, 1L);
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        when(providerCatalog.require("dashscope")).thenReturn(provider);
        when(embeddingAdapter.embedQuery(eq(provider), eq(model), anyString(), anyLong()))
                .thenReturn(new float[1024]);
        KnowledgeChunkHit hit = hit(1L, 10L, "退货政策正文");
        when(chunkRepository.tokenizeJieba(anyString())).thenReturn("退货");
        when(chunkRepository.lexicalBm25Search(anyString(), isNull(), anyInt())).thenReturn(List.of(hit));
        when(chunkRepository.vectorSearch(anyString(), eq("dashscope:text-embedding-v3"), anyDouble(), isNull(),
                anyInt())).thenThrow(new RuntimeException("vector sql down"));

        KnowledgeRetriever.SearchOutcome vectorFailed = retriever.search("退货",
                KnowledgeRetriever.SearchMode.HYBRID, null, null, null, null, null, null);
        assertTrue(vectorFailed.isLexicalAvailable());
        assertFalse(vectorFailed.isVectorAvailable());
        assertEquals(KnowledgeRetriever.REASON_VECTOR_SEARCH_FAILED, vectorFailed.getVectorError());
        assertTrue(vectorFailed.isDegraded());
        assertEquals(1, vectorFailed.getFused().size(), "向量失败后退化为词项结果");
    }

    @Test
    @DisplayName("最终注入裁剪：按 RRF 顺序单资料限条数，超预算跳过不截断且继续尝试后续较小片段")
    void selectForContextHonorsPerDocAndBudget() {
        properties.getRetrieve().setMaxPerDoc(2);
        properties.getRetrieve().setMaxContextChars(6);
        List<KnowledgeRetriever.FusedHit> fused = List.of(
                fused(1L, 10L, "12345"),
                fused(2L, 10L, "1"),
                fused(3L, 10L, "1"),
                fused(4L, 20L, "123"),
                fused(5L, 20L, "1"));
        List<KnowledgeRetriever.FusedHit> selected = retriever.selectForContext(fused);
        // 1 加入（5 字）；2 同资料第 2 条加入（5+1=6）；3 同资料超限跳过；4 / 5 超出字符预算跳过
        assertEquals(List.of(1L, 2L), selected.stream().map(KnowledgeRetriever.FusedHit::chunkId).toList());

        properties.getRetrieve().setMaxPerDoc(5);
        properties.getRetrieve().setMaxContextChars(6);
        List<KnowledgeRetriever.FusedHit> skipThenFit = retriever.selectForContext(List.of(
                fused(1L, 10L, "12345"),
                fused(4L, 20L, "123"),
                fused(5L, 20L, "1")));
        assertEquals(List.of(1L, 5L), skipThenFit.stream().map(KnowledgeRetriever.FusedHit::chunkId).toList(),
                "超预算的片段跳过，后续更小片段仍可加入");
        assertTrue(retriever.selectForContext(List.of()).isEmpty());
    }

    private static KnowledgeChunkHit hit(long chunkId, long docId, String content) {
        KnowledgeChunkHit hit = new KnowledgeChunkHit();
        hit.setChunkId(chunkId);
        hit.setDocId(docId);
        hit.setChunkIndex(0);
        hit.setTitle("资料");
        hit.setSectionPath("章节");
        hit.setContent(content);
        hit.setScore(1.0);
        return hit;
    }

    private static KnowledgeRetriever.FusedHit fused(long chunkId, long docId, String content) {
        return new KnowledgeRetriever.FusedHit(chunkId, docId, 0, "资料", "章节", content, 0.03, 1, 1);
    }
}
