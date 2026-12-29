package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeIngestProgress;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.knowledge.KnowledgeChunkPolicy;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.domain.service.normalize.MarkdownDocumentNormalizer;
import com.youyu.ai.domain.service.normalize.TxtDocumentNormalizer;
import com.youyu.ai.infrastructure.external.adapter.knowledge.KnowledgeEmbeddingAdapter;
import com.youyu.basics.api.file.FileFeignClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识库处理链路编排（不连数据库 / 不联网）：三分支重做（回源重解析 / 用 raw_text 重切 / 只重算向量）、
 * 手动停止在批前中止、失败恢复、提交时状态已变回滚不留孤儿切片。
 */
class AiKnowledgeIngestServiceTest {

    private static final long DOC_ID = 10L;
    private static final String MODEL_KEY = "dashscope:text-embedding-v3";

    private AiKnowledgeDocRepository docRepository;
    private AiKnowledgeChunkRepository chunkRepository;
    private ModelCatalog modelCatalog;
    private ProviderCatalog providerCatalog;
    private KnowledgeEmbeddingAdapter embeddingAdapter;
    private FileFeignClient fileFeignClient;
    private PlatformTransactionManager txManager;
    private AiKnowledgeIngestService service;
    private AiModelConfig embeddingModel;
    private AiProviderConfig embeddingProvider;

    @BeforeEach
    void setUp() {
        docRepository = mock(AiKnowledgeDocRepository.class);
        chunkRepository = mock(AiKnowledgeChunkRepository.class);
        modelCatalog = mock(ModelCatalog.class);
        providerCatalog = mock(ProviderCatalog.class);
        embeddingAdapter = mock(KnowledgeEmbeddingAdapter.class);
        fileFeignClient = mock(FileFeignClient.class);
        txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        service = new AiKnowledgeIngestService();
        ReflectionTestUtils.setField(service, "docRepository", docRepository);
        ReflectionTestUtils.setField(service, "chunkRepository", chunkRepository);
        ReflectionTestUtils.setField(service, "modelCatalog", modelCatalog);
        ReflectionTestUtils.setField(service, "providerCatalog", providerCatalog);
        ReflectionTestUtils.setField(service, "embeddingAdapter", embeddingAdapter);
        ReflectionTestUtils.setField(service, "normalizerRegistry",
                new DocumentNormalizerRegistry(List.of(new TxtDocumentNormalizer(), new MarkdownDocumentNormalizer())));
        ReflectionTestUtils.setField(service, "fileFeignClient", fileFeignClient);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(txManager));

        embeddingModel = AiModelConfig.create(AiModelConfig.TYPE_EMBEDDING, 1L, "text-embedding-v3",
                "向量", true, 32000, 20, 10, false, 1000, 6, 2, 1024, 10, 0, null, 0, 100, "{}");
        embeddingModel.attachProviderCode("dashscope");
        embeddingProvider = AiProviderConfig.create("dashscope", "通义", "https://example.com",
                "key", true, 30000, 2, "CUSTOM", 0, "{}");
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(embeddingModel));
        when(providerCatalog.require("dashscope")).thenReturn(embeddingProvider);
        when(docRepository.findStatus(DOC_ID)).thenReturn(AiKnowledgeDoc.STATUS_PROCESSING);
        when(docRepository.updateProgress(anyLong(), anyInt(), anyInt(), any())).thenReturn(1);
        when(docRepository.markReady(anyLong(), anyInt(), anyString(), anyString(), anyString(), any()))
                .thenReturn(1);
        when(docRepository.recoverOnFailure(anyLong(), anyString(), any())).thenReturn(1);
    }

    @Test
    @DisplayName("认领：数量非正直接返回空，不查库；正数按上限委托仓储")
    void claimPending() {
        assertTrue(service.claimPending(0).isEmpty());
        assertTrue(service.claimPending(-1).isEmpty());
        verify(docRepository, never()).claimPending(anyInt(), any());

        when(docRepository.claimPending(eq(3), any())).thenReturn(List.of(1L, 2L));
        assertEquals(List.of(1L, 2L), service.claimPending(3));
        verify(docRepository).claimPending(eq(3), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("重解析分支（reparse_requested=1）：回源文件归一化、切块、向量化，事务内删旧切片插新切片并写 READY")
    void reparseFetchesFileNormalizesAndReplacesChunks() {
        String source = "第一章 总则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。\n\n第 2 页";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                "旧内容旧切片", null, true, 1)));
        when(fileFeignClient.content("file-1")).thenReturn(source.getBytes(StandardCharsets.UTF_8));
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        verify(fileFeignClient).content("file-1");
        verify(chunkRepository).deleteByDocId(DOC_ID);
        ArgumentCaptor<List<AiKnowledgeChunk>> inserted = chunkListCaptor();
        verify(chunkRepository).batchInsert(inserted.capture());
        assertEquals(1, inserted.getValue().size());
        AiKnowledgeChunk chunk = inserted.getValue().get(0);
        assertEquals(DOC_ID, chunk.getDocId());
        assertEquals(0, chunk.getChunkIndex());
        assertEquals("第一章 总则", chunk.getSectionPath());
        assertTrue(chunk.getContent().contains("生鲜商品签收后七天内"));

        ArgumentCaptor<String> rawText = ArgumentCaptor.forClass(String.class);
        verify(docRepository).markReady(eq(DOC_ID), eq(1), eq(MODEL_KEY), rawText.capture(),
                eq(currentHash()), any(LocalDateTime.class));
        assertTrue(rawText.getValue().contains("## 第一章 总则"), "写入的应是归一化后的 Markdown");
        verify(docRepository, never()).recoverOnFailure(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("文档级切块参数生效：按资料保存的 target / max / overlap / min 切块并写回对应指纹")
    void usesDocChunkParamsForChunkingAndFingerprint() {
        String rawText = "## 退货规则\n\n" + "生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。".repeat(12);
        AiKnowledgeDoc doc = AiKnowledgeDoc.restore(DOC_ID, 1L, "退货政策", "policy.txt", "file-1", "txt", 100L, "hash",
                AiKnowledgeDoc.STATUS_PROCESSING, 0, null, null, null, rawText, "old-hash", false, null, null,
                new KnowledgeChunkParams(120, 180, 0, 30), 0, 0, 100L, LocalDateTime.now());
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc));
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        ArgumentCaptor<List<AiKnowledgeChunk>> inserted = chunkListCaptor();
        verify(chunkRepository).batchInsert(inserted.capture());
        assertTrue(inserted.getValue().size() > 1, "更小的上限应切出多片");
        assertTrue(inserted.getValue().stream().allMatch(c -> c.getContent().length() <= 180));
        String expectedHash = KnowledgeChunkPolicy.fingerprint(
                new KnowledgeChunkParams(120, 180, 0, 30), null);
        verify(docRepository).markReady(eq(DOC_ID), eq(inserted.getValue().size()), eq(MODEL_KEY), eq(rawText),
                eq(expectedHash), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("重切分支（chunk_config_hash 不一致）：用 raw_text 重切，不回源文件")
    void rechunkUsesRawTextWhenHashMismatch() {
        String rawText = "## 退货规则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(
                doc(AiKnowledgeDoc.STATUS_PROCESSING, rawText, "stale-hash", false, 1)));
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        verify(fileFeignClient, never()).content(anyString());
        verify(chunkRepository).deleteByDocId(DOC_ID);
        verify(docRepository).markReady(eq(DOC_ID), eq(1), eq(MODEL_KEY), eq(rawText), eq(currentHash()),
                any(LocalDateTime.class));
        verify(docRepository, never()).recoverOnFailure(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("重切分支：raw_text 在但切片数为 0 时也会用 raw_text 重切（不访问文件服务）")
    void rechunkWhenNoChunksExist() {
        String rawText = "## 退货规则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(
                doc(AiKnowledgeDoc.STATUS_PROCESSING, rawText, currentHash(), false, 0)));
        when(chunkRepository.countByDocId(DOC_ID)).thenReturn(0L);
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        verify(fileFeignClient, never()).content(anyString());
        verify(chunkRepository).batchInsert(anyList());
        verify(docRepository).markReady(eq(DOC_ID), eq(1), eq(MODEL_KEY), eq(rawText), eq(currentHash()), any());
    }

    @Test
    @DisplayName("重算向量分支（重处理 / 重新向量化）：读现有切片只重算向量，不重切、不改正文与分节")
    void reembedReusesExistingChunksWithoutRechunking() {
        String rawText = "## 退货规则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(
                doc(AiKnowledgeDoc.STATUS_PROCESSING, rawText, currentHash(), false, 2)));
        when(chunkRepository.countByDocId(DOC_ID)).thenReturn(2L);
        when(chunkRepository.findByDocId(DOC_ID)).thenReturn(List.of(
                AiKnowledgeChunk.restore(100L, DOC_ID, 0, "退货政策", "全文", "原切片正文0"),
                AiKnowledgeChunk.restore(101L, DOC_ID, 1, "退货政策", "全文", "原切片正文1")));
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        verify(fileFeignClient, never()).content(anyString());
        ArgumentCaptor<List<AiKnowledgeChunk>> inserted = chunkListCaptor();
        verify(chunkRepository).batchInsert(inserted.capture());
        assertEquals(2, inserted.getValue().size());
        assertEquals("原切片正文0", inserted.getValue().get(0).getContent());
        assertEquals(1, inserted.getValue().get(1).getChunkIndex());
        assertEquals("原切片正文1", inserted.getValue().get(1).getContent());
        verify(embeddingAdapter).embedForIngest(eq(DOC_ID), any(), eq(inserted.getValue()), eq(embeddingModel),
                eq(embeddingProvider), eq(16), eq(2), anyLong(), any());
        verify(docRepository).markReady(eq(DOC_ID), eq(2), eq(MODEL_KEY), eq(rawText), eq(currentHash()), any());
    }

    @Test
    @DisplayName("手动停止：每批开始前发现状态已不是 PROCESSING（CANCELLED）→ 静默退出，不删旧切片、不写新切片、不记失败")
    void stopMidwayAbortsWithoutTouchingChunksOrState() {
        String source = "第一章 总则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 1)));
        when(fileFeignClient.content("file-1")).thenReturn(source.getBytes(StandardCharsets.UTF_8));
        when(docRepository.findStatus(DOC_ID)).thenReturn(AiKnowledgeDoc.STATUS_READY);
        doAnswer(inv -> {
            KnowledgeIngestProgress progress = inv.getArgument(8);
            if (!progress.beforeBatch(0, 1)) {
                throw new KnowledgeProcessException(KnowledgeErrorCode.CANCELLED, "stopped");
            }
            return null;
        }).when(embeddingAdapter).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(), anyInt(),
                anyLong(), any());

        service.process(DOC_ID);

        // 进度初始值先落一次，停止后不会再有 afterBatch 进度更新
        verify(docRepository, times(1)).updateProgress(eq(DOC_ID), eq(0), eq(1), any());
        verify(chunkRepository, never()).deleteByDocId(anyLong());
        verify(chunkRepository, never()).batchInsert(anyList());
        verify(docRepository, never()).markReady(anyLong(), anyInt(), anyString(), anyString(), anyString(), any());
        verify(docRepository, never()).recoverOnFailure(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("向量化失败：不替换切片，按失败码恢复旧状态（chunk_count>0 由仓储恢复 READY）")
    void embedFailureRecoversWithErrorCode() {
        String source = "第一章 总则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 3)));
        when(fileFeignClient.content("file-1")).thenReturn(source.getBytes(StandardCharsets.UTF_8));
        doAnswer(inv -> {
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED, "embed failed");
        }).when(embeddingAdapter).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(), anyInt(),
                anyLong(), any());

        service.process(DOC_ID);

        verify(docRepository).recoverOnFailure(eq(DOC_ID), eq(KnowledgeErrorCode.EMBED_FAILED), any());
        verify(chunkRepository, never()).deleteByDocId(anyLong());
        verify(chunkRepository, never()).batchInsert(anyList());
        verify(docRepository, never()).markReady(anyLong(), anyInt(), anyString(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("有效字符不足 20 判 EMPTY_TEXT，记失败码且不进入 embedding")
    void shortContentFailsWithEmptyText() {
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 0)));
        when(fileFeignClient.content("file-1")).thenReturn("太短".getBytes(StandardCharsets.UTF_8));

        service.process(DOC_ID);

        verify(docRepository).recoverOnFailure(eq(DOC_ID), eq(KnowledgeErrorCode.EMPTY_TEXT), any());
        verify(embeddingAdapter, never()).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(),
                anyInt(), anyLong(), any());
    }

    @Test
    @DisplayName("归一化后有效字符超过 200000 判 TOO_LONG，记失败码且不进入 embedding")
    void tooLongContentFailsWithTooLong() {
        String source = "生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。".repeat(8000);
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 0)));
        when(fileFeignClient.content("file-1")).thenReturn(source.getBytes(StandardCharsets.UTF_8));

        service.process(DOC_ID);

        verify(docRepository).recoverOnFailure(eq(DOC_ID), eq(KnowledgeErrorCode.TOO_LONG), any());
        verify(embeddingAdapter, never()).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(),
                anyInt(), anyLong(), any());
    }

    @Test
    @DisplayName("未启用 EMBEDDING 模型：直接记 EMBED_NOT_CONFIGURED，不回源文件")
    void missingEmbeddingModelFailsWithEmbedNotConfigured() {
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.empty());
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 0)));

        service.process(DOC_ID);

        verify(docRepository).recoverOnFailure(eq(DOC_ID), eq(KnowledgeErrorCode.EMBED_NOT_CONFIGURED), any());
        verify(fileFeignClient, never()).content(anyString());
    }

    @Test
    @DisplayName("回源文件失败：判 PARSE_FAILED 并记失败码，不覆盖已有切片")
    void fileFetchFailureFailsWithParseFailed() {
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 2)));
        when(fileFeignClient.content("file-1")).thenThrow(new RuntimeException("feign down"));

        service.process(DOC_ID);

        verify(docRepository).recoverOnFailure(eq(DOC_ID), eq(KnowledgeErrorCode.PARSE_FAILED), any());
        verify(chunkRepository, never()).deleteByDocId(anyLong());
        verify(chunkRepository, never()).batchInsert(anyList());
    }

    @Test
    @DisplayName("提交时状态 CAS 命中 0 行：回滚切片事务（不留孤儿切片），不写失败恢复状态")
    void markReadyCasMissRollsBackWithoutRecoveringState() {
        String source = "第一章 总则\n\n生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。";
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PROCESSING,
                null, null, false, 1)));
        when(fileFeignClient.content("file-1")).thenReturn(source.getBytes(StandardCharsets.UTF_8));
        when(docRepository.markReady(anyLong(), anyInt(), anyString(), anyString(), anyString(), any()))
                .thenReturn(0);
        stubEmbeddingSuccess();

        service.process(DOC_ID);

        verify(txManager).rollback(any());
        verify(txManager, never()).commit(any());
        verify(docRepository, never()).recoverOnFailure(anyLong(), anyString(), any());
    }

    @Test
    @DisplayName("资料不存在或不在 PROCESSING：直接跳过，不回源文件、不改状态")
    void skipsWhenMissingOrNotProcessing() {
        when(docRepository.findById(DOC_ID)).thenReturn(Optional.empty());
        service.process(DOC_ID);

        when(docRepository.findById(DOC_ID)).thenReturn(Optional.of(doc(AiKnowledgeDoc.STATUS_PENDING,
                null, null, false, 0)));
        service.process(DOC_ID);

        verify(fileFeignClient, never()).content(anyString());
        verify(embeddingAdapter, never()).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(),
                anyInt(), anyLong(), any());
        verify(docRepository, never()).markReady(anyLong(), anyInt(), anyString(), anyString(), anyString(), any());
        verify(docRepository, never()).recoverOnFailure(anyLong(), anyString(), any());
    }

    // ==================== 工具 ====================

    private String currentHash() {
        return KnowledgeChunkPolicy.fingerprint(
                new KnowledgeChunkParams(KnowledgeChunkPolicy.DEFAULT_TARGET_CHARS,
                        KnowledgeChunkPolicy.DEFAULT_MAX_CHARS, KnowledgeChunkPolicy.DEFAULT_OVERLAP_CHARS,
                        KnowledgeChunkPolicy.DEFAULT_MIN_CHARS), null);
    }

    private AiKnowledgeDoc doc(String status, String rawText, String configHash, boolean reparseRequested,
                               int chunkCount) {
        return AiKnowledgeDoc.restore(DOC_ID, 1L, "退货政策", "policy.txt", "file-1", "txt", 100L, "hash", status,
                chunkCount, null, null, null, rawText, configHash, reparseRequested, null, null,
                new KnowledgeChunkParams(KnowledgeChunkPolicy.DEFAULT_TARGET_CHARS,
                        KnowledgeChunkPolicy.DEFAULT_MAX_CHARS, KnowledgeChunkPolicy.DEFAULT_OVERLAP_CHARS,
                        KnowledgeChunkPolicy.DEFAULT_MIN_CHARS),
                0, 0, 100L, LocalDateTime.now());
    }

    private void stubEmbeddingSuccess() {
        doAnswer(inv -> {
            List<AiKnowledgeChunk> chunks = inv.getArgument(2);
            KnowledgeIngestProgress progress = inv.getArgument(8);
            if (!progress.beforeBatch(0, chunks.size())) {
                throw new KnowledgeProcessException(KnowledgeErrorCode.CANCELLED, "stopped");
            }
            progress.afterBatch(chunks.size(), chunks.size());
            return null;
        }).when(embeddingAdapter).embedForIngest(anyLong(), any(), anyList(), any(), any(), anyInt(), anyInt(),
                anyLong(), any());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ArgumentCaptor<List<AiKnowledgeChunk>> chunkListCaptor() {
        return (ArgumentCaptor) ArgumentCaptor.forClass(List.class);
    }
}
