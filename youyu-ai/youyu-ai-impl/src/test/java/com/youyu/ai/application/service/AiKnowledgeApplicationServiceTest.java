package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.KnowledgeChunkConfigRequest;
import com.youyu.ai.application.dto.KnowledgeDebugRequest;
import com.youyu.ai.application.dto.KnowledgeReembedRequest;
import com.youyu.ai.application.dto.KnowledgeUploadRequest;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeSearchScope;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.domain.service.normalize.MarkdownDocumentNormalizer;
import com.youyu.ai.domain.service.normalize.TxtDocumentNormalizer;
import com.youyu.ai.interfaces.vo.KnowledgeDebugVO;
import com.youyu.ai.interfaces.vo.KnowledgeDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeDocVO;
import com.youyu.ai.interfaces.vo.KnowledgeUploadVO;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserInfo;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.framework.context.UserContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识库管理应用服务（不连数据库 / 不联网）：上传登记校验与去重、状态守卫、重新向量化筛选、
 * 详情分页与预览截断、删除事务顺序、检索调试台参数校验与 VO 映射。
 */
class AiKnowledgeApplicationServiceTest {

    private static final long USER = 1001L;
    private static final String FILE_ID = "file-1";
    private static final String CURRENT_MODEL = "dashscope:text-embedding-v3";
    private static final String OLD_MODEL = "dashscope:text-embedding-v2";

    private AiKnowledgeDocRepository docRepository;
    private AiKnowledgeBaseRepository baseRepository;
    private AiKnowledgeChunkRepository chunkRepository;
    private ModelCatalog modelCatalog;
    private FileFeignClient fileFeignClient;
    private KnowledgeRetriever knowledgeRetriever;
    private OperLogPublisher operLogPublisher;
    private PlatformTransactionManager txManager;
    private AiKnowledgeApplicationService service;

    @BeforeEach
    void setUp() {
        docRepository = mock(AiKnowledgeDocRepository.class);
        baseRepository = mock(AiKnowledgeBaseRepository.class);
        chunkRepository = mock(AiKnowledgeChunkRepository.class);
        modelCatalog = mock(ModelCatalog.class);
        fileFeignClient = mock(FileFeignClient.class);
        knowledgeRetriever = mock(KnowledgeRetriever.class);
        operLogPublisher = mock(OperLogPublisher.class);
        txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        service = new AiKnowledgeApplicationService();
        ReflectionTestUtils.setField(service, "normalizerRegistry", new DocumentNormalizerRegistry(
                List.of(new TxtDocumentNormalizer(), new MarkdownDocumentNormalizer())));
        ReflectionTestUtils.setField(service, "docRepository", docRepository);
        ReflectionTestUtils.setField(service, "baseRepository", baseRepository);
        AiKnowledgeBase base = AiKnowledgeBase.restore(1L, "默认库", null, "PUBLIC", USER, null, null);
        when(baseRepository.findById(1L)).thenReturn(Optional.of(base));
        when(baseRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(base));
        when(baseRepository.listAll()).thenReturn(List.of(base));
        ReflectionTestUtils.setField(service, "chunkRepository", chunkRepository);
        ReflectionTestUtils.setField(service, "modelCatalog", modelCatalog);
        ReflectionTestUtils.setField(service, "fileFeignClient", fileFeignClient);
        ReflectionTestUtils.setField(service, "knowledgeRetriever", knowledgeRetriever);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(txManager));
        ReflectionTestUtils.setField(service, "operLogPublisher", operLogPublisher);

        UserContextHolder.setUserInfo(UserInfo.builder().userId(USER).build());
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(embeddingModel()));
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clear();
    }

    // ==================== 上传登记 ====================

    @Test
    @DisplayName("上传登记：校验通过落 PENDING 并记录内容指纹 / 文件信息，写操作日志")
    void uploadRegistersPendingDoc() {
        byte[] content = "生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.md", "md", "text/markdown", content);
        when(docRepository.findByKbIdAndContentHash(eq(1L), anyString())).thenReturn(Optional.empty());
        when(docRepository.save(any())).thenReturn(88L);

        KnowledgeUploadVO vo = service.upload(uploadRequest("退货政策"));

        assertEquals(88L, vo.getDocId());
        assertEquals(AiKnowledgeDoc.STATUS_PENDING, vo.getStatus());
        ArgumentCaptor<AiKnowledgeDoc> saved = ArgumentCaptor.forClass(AiKnowledgeDoc.class);
        verify(docRepository).save(saved.capture());
        AiKnowledgeDoc doc = saved.getValue();
        assertEquals("退货政策", doc.getTitle());
        assertEquals(FILE_ID, doc.getFileId());
        assertEquals("md", doc.getFileExt());
        assertEquals(content.length, doc.getFileSize());
        assertEquals(sha256Hex(content), doc.getContentHash());
        assertEquals(AiKnowledgeDoc.STATUS_PENDING, doc.getStatus());
        verify(operLogPublisher).publish(any());
    }

    @Test
    @DisplayName("上传登记：获取知识库行锁时库已被删除 → 拒绝保存，避免孤儿资料")
    void uploadRejectsBaseDeletedBeforeLock() {
        byte[] content = "生鲜商品签收后七天内可以申请无理由退货。".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.md", "md", "text/markdown", content);
        when(docRepository.findByKbIdAndContentHash(eq(1L), anyString())).thenReturn(Optional.empty());
        when(baseRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND,
                () -> service.upload(uploadRequest("退货政策")));
        verify(docRepository, never()).save(any());
    }

    @Test
    @DisplayName("上传登记：TXT 支持分隔符转义与最大 token，并随资料落库；md 不支持")
    void uploadKeepsTxtOptions() {
        byte[] content = "第一章 总则\n\n生鲜商品七天内可退货。".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.txt", "txt", "text/plain", content);
        when(docRepository.findByKbIdAndContentHash(eq(1L), anyString())).thenReturn(Optional.empty());
        when(docRepository.save(any())).thenReturn(12L);

        KnowledgeUploadRequest request = uploadRequest("退货政策");
        request.setTxtSeparator("\\n===\\n");
        request.setMaxTokens(300);
        service.upload(request);

        ArgumentCaptor<AiKnowledgeDoc> saved = ArgumentCaptor.forClass(AiKnowledgeDoc.class);
        verify(docRepository).save(saved.capture());
        assertEquals("\n===\n", saved.getValue().getTxtSeparator(), "\\n 转义应转为真实换行");
        assertEquals(300, saved.getValue().getMaxTokens());
        KnowledgeChunkParams params = saved.getValue().getChunkParams();
        assertEquals(600, params.maxChars(), "maxTokens=300 按 1 token≈2 字符换算为 600");
        assertEquals(480, params.targetChars(), "目标长度按默认 80% 比例同步缩放");
        assertEquals(60, params.overlapChars());
        assertEquals(50, params.minChars());

        // md 传 TXT 选项直接拒绝
        stubFile(FILE_ID, "policy.md", "md", "text/markdown", content);
        KnowledgeUploadRequest mdRequest = uploadRequest("退货政策");
        mdRequest.setMaxTokens(300);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_TXT_OPTIONS_ONLY_TXT,
                () -> service.upload(mdRequest));
    }

    @Test
    @DisplayName("上传登记：扩展名不在白名单 → 参数非法")
    void uploadRejectsUnsupportedExt() {
        byte[] content = "pdf content".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.pdf", "pdf", "application/pdf", content);

        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_UNSUPPORTED_TYPE,
                () -> service.upload(uploadRequest("退货政策")));
        verify(docRepository, never()).save(any());
    }

    @Test
    @DisplayName("上传登记：文件元信息大小超过 10MB / 内容为空 → 参数非法")
    void uploadRejectsTooLargeAndEmptyFile() {
        byte[] content = "0123456789abc".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.txt", "txt", "text/plain", content);
        FileMetaVO tooLarge = new FileMetaVO();
        tooLarge.setFileId(FILE_ID);
        tooLarge.setFileName("policy.txt");
        tooLarge.setFileSize(10_485_761L);
        tooLarge.setExt("txt");
        when(fileFeignClient.meta(FILE_ID)).thenReturn(com.youyu.common.model.Result.success(tooLarge));
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_TOO_LARGE,
                () -> service.upload(uploadRequest("退货政策")));

        stubFile(FILE_ID, "policy.txt", "txt", "text/plain", new byte[0]);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_EMPTY,
                () -> service.upload(uploadRequest("退货政策")));
        verify(docRepository, never()).save(any());
    }

    @Test
    @DisplayName("上传登记：内容指纹已存在 / 并发唯一键冲突都转同一业务错误")
    void uploadRejectsDuplicateContent() {
        byte[] content = "生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.md", "md", "text/markdown", content);
        when(docRepository.findByKbIdAndContentHash(eq(1L), eq(sha256Hex(content)))).thenReturn(Optional.of(doc(1L,
                AiKnowledgeDoc.STATUS_READY, null, 1)));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DUPLICATE,
                () -> service.upload(uploadRequest("退货政策")));
        verify(docRepository, never()).save(any());

        when(docRepository.findByKbIdAndContentHash(eq(1L), eq(sha256Hex(content)))).thenReturn(Optional.empty());
        when(docRepository.save(any())).thenThrow(new DuplicateKeyException("uk_knowledge_doc_content_hash"));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DUPLICATE,
                () -> service.upload(uploadRequest("退货政策")));
    }

    @Test
    @DisplayName("上传登记：文件归属校验失败（不属于当前用户 / 文件元信息读取失败）")
    void uploadRejectsForeignOrUnreadableFile() {
        byte[] content = "生鲜商品签收后七天内可以申请无理由退货。".getBytes(StandardCharsets.UTF_8);
        when(fileFeignClient.owned(any(FileOwnershipRequest.class))).thenReturn(
                com.youyu.common.model.Result.success(List.of("other-file")));
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_INVALID,
                () -> service.upload(uploadRequest("退货政策")));

        when(fileFeignClient.owned(any(FileOwnershipRequest.class))).thenThrow(new RuntimeException("down"));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED,
                () -> service.upload(uploadRequest("退货政策")));

        when(fileFeignClient.owned(any(FileOwnershipRequest.class))).thenReturn(
                com.youyu.common.model.Result.success(List.of(FILE_ID)));
        when(fileFeignClient.meta(FILE_ID)).thenThrow(new RuntimeException("meta down"));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED,
                () -> service.upload(uploadRequest("退货政策")));

        org.mockito.Mockito.doReturn(com.youyu.common.model.Result.error("meta error"))
                .when(fileFeignClient).meta(FILE_ID);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_INVALID,
                () -> service.upload(uploadRequest("退货政策")));

        FileMetaVO meta = new FileMetaVO();
        meta.setFileId(FILE_ID);
        meta.setFileName("policy.txt");
        meta.setFileSize((long) content.length);
        meta.setExt("txt");
        when(fileFeignClient.meta(FILE_ID)).thenReturn(com.youyu.common.model.Result.success(meta));
        when(fileFeignClient.content(FILE_ID)).thenThrow(new RuntimeException("content down"));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED,
                () -> service.upload(uploadRequest("退货政策")));
    }

    @Test
    @DisplayName("上传登记：自定义文档级切块参数按未传字段补默认值并落库")
    void uploadSavesCustomChunkParams() {
        byte[] content = "生鲜商品签收后七天内可以申请无理由退货，请保持商品完好。".getBytes(StandardCharsets.UTF_8);
        stubFile(FILE_ID, "policy.md", "md", "text/markdown", content);
        when(docRepository.findByKbIdAndContentHash(eq(1L), anyString())).thenReturn(Optional.empty());
        when(docRepository.save(any())).thenReturn(88L);

        KnowledgeUploadRequest request = uploadRequest("退货政策");
        request.setMaxChars(1000);
        request.setOverlapChars(0);
        service.upload(request);

        ArgumentCaptor<AiKnowledgeDoc> saved = ArgumentCaptor.forClass(AiKnowledgeDoc.class);
        verify(docRepository).save(saved.capture());
        AiKnowledgeDoc doc = saved.getValue();
        KnowledgeChunkParams params = doc.getChunkParams();
        assertEquals(800, params.targetChars(), "仅传 maxChars 时目标长度按 80% 推导");
        assertEquals(1000, params.maxChars());
        assertEquals(0, params.overlapChars());
        assertEquals(50, params.minChars());
    }

    @Test
    @DisplayName("修改切块参数：仅 READY/FAILED 可改，全量覆盖四项参数，CAS 未命中报状态错误")
    void updateChunkConfigGuardsAndMarksPending() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(doc(1L, AiKnowledgeDoc.STATUS_READY, CURRENT_MODEL, 2)));
        when(docRepository.markPendingForChunkConfig(1L, 600, 800, 80, 50, LocalDateTime.now())).thenReturn(1);
        when(docRepository.markPendingForChunkConfig(anyLong(), anyInt(), anyInt(), anyInt(), anyInt(), any()))
                .thenReturn(1);

        KnowledgeChunkConfigRequest request = new KnowledgeChunkConfigRequest();
        request.setId(1L);
        request.setTargetChars(600);
        request.setMaxChars(800);
        request.setOverlapChars(80);
        request.setMinChars(50);
        assertEquals(AiKnowledgeDoc.STATUS_PENDING, service.updateChunkConfig(request));
        verify(docRepository).markPendingForChunkConfig(eq(1L), eq(600), eq(800), eq(80), eq(50), any());
        verify(operLogPublisher).publish(any());

        when(docRepository.findById(2L)).thenReturn(Optional.of(doc(2L, AiKnowledgeDoc.STATUS_PROCESSING, null, 2)));
        request.setId(2L);
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID,
                () -> service.updateChunkConfig(request));
        verify(docRepository, never()).markPendingForChunkConfig(eq(2L), anyInt(), anyInt(), anyInt(), anyInt(),
                any());
    }

    // ==================== 列表 / 详情 ====================

    @Test
    @DisplayName("列表：按当前启用向量模型计算 stale；失败原因按错误码给文案")
    void listMapsStaleAndErrorMessage() {
        AiKnowledgeDoc stale = doc(1L, AiKnowledgeDoc.STATUS_READY, OLD_MODEL, 2);
        AiKnowledgeDoc current = doc(2L, AiKnowledgeDoc.STATUS_READY, CURRENT_MODEL, 2);
        AiKnowledgeDoc failed = docWithError(3L, AiKnowledgeDoc.STATUS_FAILED, "PARSE_FAILED", null, 0);
        when(docRepository.findAllSummaries()).thenReturn(List.of(stale, current, failed));

        List<KnowledgeDocVO> list = service.list(null);

        assertEquals(3, list.size());
        assertTrue(list.get(0).getStale());
        assertFalse(list.get(1).getStale());
        assertEquals("PARSE_FAILED", list.get(2).getErrorCode());
        assertEquals(AiI18nKey.AI_KNOWLEDGE_ERROR_PARSE_FAILED, list.get(2).getErrorMessage());
    }

    @Test
    @DisplayName("详情：raw_text 预览截 2000 字、切片正文截 300 字；非法分页归一化并夹到最大页大小")
    void detailTruncatesPreviewAndNormalizesPaging() {
        String rawText = "退".repeat(2500);
        AiKnowledgeDoc doc = AiKnowledgeDoc.restore(5L, 1L, "退货政策", "policy.md", FILE_ID, "md", 100L, "hash",
                AiKnowledgeDoc.STATUS_READY, 5, null, null, OLD_MODEL, rawText, "cfg", false, null, null,
                new KnowledgeChunkParams(640, 800, 80, 60), 5, 5, USER, LocalDateTime.now());
        when(docRepository.findById(5L)).thenReturn(Optional.of(doc));
        when(chunkRepository.countByDocId(5L)).thenReturn(5L);
        AiKnowledgeChunk chunk = AiKnowledgeChunk.restore(100L, 5L, 0, "退货政策", "章节A", "正".repeat(400));
        when(chunkRepository.findPage(5L, 0, 100)).thenReturn(List.of(chunk));

        KnowledgeDetailVO vo = service.detail(5L, 0, 999);

        assertEquals(2000, vo.getRawTextPreview().length());
        assertEquals(1, vo.getPage());
        assertEquals(100, vo.getSize(), "size 夹到上限 100");
        assertEquals("章节A", vo.getChunks().get(0).getSectionPath());
        assertEquals(300, vo.getChunks().get(0).getContent().length());
        assertTrue(vo.getStale());
        assertFalse(vo.getSearchable(), "旧模型切片不参与检索");
        assertEquals(640, vo.getTargetChars());
        assertEquals(800, vo.getMaxChars());
        assertEquals(80, vo.getOverlapChars());
        assertEquals(60, vo.getMinChars());
        verify(chunkRepository).findPage(5L, 0, 100);

        // scan 偏移超过总数时不查切片
        when(chunkRepository.countByDocId(5L)).thenReturn(5L);
        KnowledgeDetailVO emptyPage = service.detail(5L, 3, 20);
        assertEquals(3, emptyPage.getPage());
        assertTrue(emptyPage.getChunks().isEmpty());
    }

    @Test
    @DisplayName("详情：资料不存在 → 资源不存在业务错误")
    void detailMissingDocFails() {
        when(docRepository.findById(404L)).thenReturn(Optional.empty());
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND,
                () -> service.detail(404L, 1, 20));
    }

    // ==================== 状态流转（reprocess / reparse / stop） ====================

    @Test
    @DisplayName("重新处理：仅 READY / FAILED 可置 PENDING；CAS 未命中（并发状态变化）也拒绝")
    void reprocessGuardsStateAndCas() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(doc(1L, AiKnowledgeDoc.STATUS_READY, null, 1)));
        when(docRepository.markPending(eq(1L), any())).thenReturn(1);
        assertEquals(AiKnowledgeDoc.STATUS_PENDING, service.reprocess(1L));

        when(docRepository.findById(2L)).thenReturn(Optional.of(doc(2L, AiKnowledgeDoc.STATUS_PROCESSING, null, 1)));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID, () -> service.reprocess(2L));
        verify(docRepository, never()).markPending(eq(2L), any());

        when(docRepository.findById(3L)).thenReturn(Optional.of(doc(3L, AiKnowledgeDoc.STATUS_FAILED, null, 0)));
        when(docRepository.markPending(eq(3L), any())).thenReturn(0);
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID, () -> service.reprocess(3L));
    }

    @Test
    @DisplayName("重解析：READY / FAILED 可置 PENDING + reparse_requested；PROCESSING / PENDING 拒绝")
    void reparseGuardsState() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(doc(1L, AiKnowledgeDoc.STATUS_READY, null, 1)));
        when(docRepository.markPendingForReparse(eq(1L), any())).thenReturn(1);
        assertEquals(AiKnowledgeDoc.STATUS_PENDING, service.reparse(1L));

        when(docRepository.findById(2L)).thenReturn(Optional.of(doc(2L, AiKnowledgeDoc.STATUS_PENDING, null, 0)));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID, () -> service.reparse(2L));
        verify(docRepository, never()).markPendingForReparse(eq(2L), any());
    }

    @Test
    @DisplayName("手动停止：有旧切片恢复 READY，无切片 FAILED；非 PROCESSING 拒绝")
    void stopRestoresReadyOrFailed() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(doc(1L, AiKnowledgeDoc.STATUS_PROCESSING, null, 2)));
        when(docRepository.markStopped(eq(1L), any())).thenReturn(1);
        assertEquals(AiKnowledgeDoc.STATUS_READY, service.stop(1L));

        when(docRepository.findById(2L)).thenReturn(Optional.of(doc(2L, AiKnowledgeDoc.STATUS_PROCESSING, null, 0)));
        when(docRepository.markStopped(eq(2L), any())).thenReturn(1);
        assertEquals(AiKnowledgeDoc.STATUS_FAILED, service.stop(2L));

        when(docRepository.findById(3L)).thenReturn(Optional.of(doc(3L, AiKnowledgeDoc.STATUS_READY, null, 2)));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID, () -> service.stop(3L));

        when(docRepository.findById(4L)).thenReturn(Optional.of(doc(4L, AiKnowledgeDoc.STATUS_PROCESSING, null, 2)));
        when(docRepository.markStopped(eq(4L), any())).thenReturn(0);
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID, () -> service.stop(4L));
    }

    // ==================== 重新向量化 ====================

    @Test
    @DisplayName("重新向量化（不传 docIds）：只选 READY/FAILED 且有切片、已 stale 的资料")
    void reembedSelectsOnlyStaleEligibleDocs() {
        AiKnowledgeDoc staleReady = doc(1L, AiKnowledgeDoc.STATUS_READY, OLD_MODEL, 2);
        AiKnowledgeDoc staleFailedWithChunks = docWithError(2L, AiKnowledgeDoc.STATUS_FAILED, "EMBED_FAILED",
                OLD_MODEL, 1);
        AiKnowledgeDoc staleFailedNoChunks = docWithError(3L, AiKnowledgeDoc.STATUS_FAILED, "PARSE_FAILED",
                OLD_MODEL, 0);
        AiKnowledgeDoc stalePending = doc(4L, AiKnowledgeDoc.STATUS_PENDING, OLD_MODEL, 2);
        AiKnowledgeDoc currentReady = doc(5L, AiKnowledgeDoc.STATUS_READY, CURRENT_MODEL, 2);
        AiKnowledgeDoc neverProcessed = doc(6L, AiKnowledgeDoc.STATUS_READY, null, 2);
        when(docRepository.findAllSummaries()).thenReturn(List.of(staleReady, staleFailedWithChunks,
                staleFailedNoChunks, stalePending, currentReady, neverProcessed));
        when(docRepository.markPendingBatch(anyList(), any())).thenReturn(2);

        int queued = service.reembed(null);

        assertEquals(2, queued);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> ids = ArgumentCaptor.forClass(List.class);
        verify(docRepository).markPendingBatch(ids.capture(), any());
        assertEquals(List.of(1L, 2L), ids.getValue());
    }

    @Test
    @DisplayName("重新向量化（指定 docIds）：跳过不可重建的资料；资料不存在则报错；无目标不落库")
    void reembedWithExplicitIds() {
        AiKnowledgeDoc eligible = doc(1L, AiKnowledgeDoc.STATUS_READY, CURRENT_MODEL, 2);
        AiKnowledgeDoc ineligible = doc(2L, AiKnowledgeDoc.STATUS_PENDING, OLD_MODEL, 2);
        when(docRepository.findById(1L)).thenReturn(Optional.of(eligible));
        when(docRepository.findById(2L)).thenReturn(Optional.of(ineligible));
        when(docRepository.markPendingBatch(anyList(), any())).thenReturn(1);

        KnowledgeReembedRequest request = new KnowledgeReembedRequest();
        request.setDocIds(List.of(1L, 2L));
        assertEquals(1, service.reembed(request));
        verify(docRepository).markPendingBatch(eq(List.of(1L)), any());

        when(docRepository.findById(404L)).thenReturn(Optional.empty());
        KnowledgeReembedRequest missing = new KnowledgeReembedRequest();
        missing.setDocIds(List.of(404L));
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND,
                () -> service.reembed(missing));
    }

    @Test
    @DisplayName("重新向量化：无目标返回 0 不落库；未启用向量模型直接拒绝")
    void reembedNoTargetsAndNoEmbeddingModel() {
        when(docRepository.findAllSummaries()).thenReturn(List.of(doc(1L, AiKnowledgeDoc.STATUS_READY,
                CURRENT_MODEL, 2)));
        assertEquals(0, service.reembed(new KnowledgeReembedRequest()));
        verify(docRepository, never()).markPendingBatch(anyList(), any());

        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.empty());
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_ERROR_EMBED_NOT_CONFIGURED,
                () -> service.reembed(new KnowledgeReembedRequest()));
    }

    // ==================== 删除 ====================

    @Test
    @DisplayName("删除资料：同一事务内先物理删切片再逻辑删资料，写操作日志")
    void deleteRemovesChunksThenDocInTransaction() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(doc(1L, AiKnowledgeDoc.STATUS_READY, null, 2)));
        when(docRepository.removeById(1L)).thenReturn(true);

        service.delete(1L);

        InOrder order = inOrder(chunkRepository, docRepository);
        order.verify(chunkRepository).deleteByDocId(1L);
        order.verify(docRepository).removeById(1L);
        verify(operLogPublisher).publish(any());
    }

    @Test
    @DisplayName("删除资料：资料不存在报错；并发下逻辑删未命中（已删）抛业务错误并回滚")
    void deleteMissingOrConcurrentlyRemoved() {
        when(docRepository.findById(404L)).thenReturn(Optional.empty());
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND, () -> service.delete(404L));

        when(docRepository.findById(2L)).thenReturn(Optional.of(doc(2L, AiKnowledgeDoc.STATUS_READY, null, 1)));
        when(docRepository.removeById(2L)).thenReturn(false);
        assertFault(BusinessFaultException.class, AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND, () -> service.delete(2L));
        verify(txManager).rollback(any());
    }

    // ==================== 检索调试台 ====================

    @Test
    @DisplayName("检索调试：查询词去空白后透传参数，完整映射通道命中 / 融合 / 裁剪结果")
    void debugMapsFullOutcome() {
        KnowledgeChunkHit lexicalHit = hit(1L, 10L, 0, "退货政策", "第二章", "正文A", 2.5);
        KnowledgeChunkHit vectorHit = hit(2L, 11L, 1, "运费说明", "第三章", "正文B", 0.2);
        KnowledgeRetriever.FusedHit fused = new KnowledgeRetriever.FusedHit(2L, 11L, 1, "运费说明", "第三章",
                "正文B", 1.0 / 62 + 1.0 / 61, 1, 2);
        KnowledgeRetriever.FusedHit selected = new KnowledgeRetriever.FusedHit(1L, 10L, 0, "退货政策", "第二章",
                "正文A", 1.0 / 61, 2, 1);
        KnowledgeRetriever.SearchOutcome outcome = new KnowledgeRetriever.SearchOutcome(
                KnowledgeLexicalStrategy.TS_RANK, List.of("退货", "规则"), CURRENT_MODEL, true, null,
                true, null, false, 123L, 45L, 12L, List.of(lexicalHit), List.of(vectorHit),
                List.of(fused), List.of(selected));
        when(knowledgeRetriever.search("退货怎么算", KnowledgeRetriever.SearchMode.HYBRID, 5, 6, 7, 0.5,
                KnowledgeSearchScope.ofDebug(9L, null), KnowledgeLexicalStrategy.TS_RANK)).thenReturn(outcome);

        KnowledgeDebugRequest request = new KnowledgeDebugRequest();
        request.setQuery("  退货怎么算  ");
        request.setMode("HYBRID");
        request.setLexicalStrategy("ts_rank");
        request.setVectorTopK(5);
        request.setLexicalTopK(6);
        request.setFusionTopK(7);
        request.setMaxDistance(0.5);
        request.setDocId(9L);

        KnowledgeDebugVO vo = service.debug(request);

        assertEquals("退货怎么算", vo.getQuery());
        assertEquals("HYBRID", vo.getMode());
        assertEquals("TS_RANK", vo.getLexicalStrategy());
        assertEquals(List.of("退货", "规则"), vo.getQueryTokens());
        assertEquals(CURRENT_MODEL, vo.getEmbeddingModel());
        assertTrue(vo.isLexicalAvailable());
        assertTrue(vo.isVectorAvailable());
        assertFalse(vo.isDegraded());
        assertNull(vo.getLexicalError());
        assertNull(vo.getVectorError());
        assertEquals(123L, vo.getElapsedMs());
        assertEquals(45L, vo.getVectorElapsedMs());
        assertEquals(12L, vo.getLexicalElapsedMs());

        assertEquals(1, vo.getLexicalHits().size());
        assertEquals(1L, vo.getLexicalHits().get(0).getChunkId());
        assertEquals("退货政策", vo.getLexicalHits().get(0).getTitle());
        assertEquals("第二章", vo.getLexicalHits().get(0).getSectionPath());
        assertEquals(2.5, vo.getLexicalHits().get(0).getRank(), 0.0001);
        assertEquals(0, vo.getLexicalHits().get(0).getChunkIndex());
        assertEquals("正文A", vo.getLexicalHits().get(0).getContent());

        assertEquals(1, vo.getVectorHits().size());
        assertEquals(0.2, vo.getVectorHits().get(0).getDistance(), 0.0001);
        assertEquals("正文B", vo.getVectorHits().get(0).getContent());

        assertEquals(1, vo.getFused().size());
        assertEquals(1, vo.getFused().get(0).getVectorRank());
        assertEquals(2, vo.getFused().get(0).getLexicalRank());
        assertEquals("正文B", vo.getFused().get(0).getContent());
        assertEquals(1, vo.getSelected().size());
        assertEquals(1L, vo.getSelected().get(0).getChunkId());
    }

    @Test
    @DisplayName("检索调试：非法 mode / 词项策略 / topK / 最大距离 / 超长 query 均按参数错误拒绝")
    void debugValidatesParams() {
        KnowledgeDebugRequest base = new KnowledgeDebugRequest();
        base.setQuery("退货");
        base.setMode("HYBRID");

        base.setMode("bogus");
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_MODE_INVALID, () -> service.debug(base));

        base.setMode("HYBRID");
        base.setLexicalStrategy("unknown");
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_LEXICAL_STRATEGY_INVALID,
                () -> service.debug(base));

        base.setLexicalStrategy(null);
        base.setVectorTopK(51);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_TOP_K_INVALID,
                () -> service.debug(base));

        base.setVectorTopK(0);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_TOP_K_INVALID,
                () -> service.debug(base));

        base.setVectorTopK(null);
        base.setFusionTopK(51);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_TOP_K_INVALID,
                () -> service.debug(base));

        base.setFusionTopK(null);
        base.setMaxDistance(-0.1);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_MAX_DISTANCE_INVALID,
                () -> service.debug(base));

        base.setMaxDistance(2.1);
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_MAX_DISTANCE_INVALID,
                () -> service.debug(base));

        base.setMaxDistance(null);
        base.setQuery("x".repeat(501));
        assertFault(ClientFaultException.class, AiI18nKey.AI_KNOWLEDGE_QUERY_TOO_LONG, () -> service.debug(base));

        verify(knowledgeRetriever, never()).search(anyString(), any(KnowledgeRetriever.SearchMode.class),
                any(), any(), any(), any(), any(KnowledgeSearchScope.class), any());
    }

    // ==================== 工具 ====================

    private static AiModelConfig embeddingModel() {
        AiModelConfig model = AiModelConfig.create(AiModelConfig.TYPE_EMBEDDING, 1L, "text-embedding-v3",
                "向量", true, 32000, 20, 10, false, 1000, 6, 2, 1024, 10, 0, null, 0, 100, "{}");
        model.attachProviderCode("dashscope");
        return model;
    }

    private static KnowledgeUploadRequest uploadRequest(String title) {
        KnowledgeUploadRequest request = new KnowledgeUploadRequest();
        request.setKbId(1L);
        request.setTitle(title);
        request.setFileId(FILE_ID);
        return request;
    }

    private void stubFile(String fileId, String fileName, String ext, String contentType, byte[] content) {
        when(fileFeignClient.owned(any(FileOwnershipRequest.class))).thenReturn(
                com.youyu.common.model.Result.success(List.of(fileId)));
        FileMetaVO meta = new FileMetaVO();
        meta.setFileId(fileId);
        meta.setFileName(fileName);
        meta.setFileSize((long) content.length);
        meta.setContentType(contentType);
        meta.setExt(ext);
        when(fileFeignClient.meta(fileId)).thenReturn(com.youyu.common.model.Result.success(meta));
        when(fileFeignClient.content(fileId)).thenReturn(content);
    }

    private static AiKnowledgeDoc doc(long id, String status, String embeddingModel, int chunkCount) {
        return docWithError(id, status, null, embeddingModel, chunkCount);
    }

    private static AiKnowledgeDoc docWithError(long id, String status, String errorCode, String embeddingModel,
                                               int chunkCount) {
        return AiKnowledgeDoc.restore(id, 1L, "退货政策", "policy.md", FILE_ID, "md", 100L, "hash", status,
                chunkCount, errorCode, null, embeddingModel, null, null, false, null, null,
                new KnowledgeChunkParams(400, 500, 60, 50), 0, 0, USER, LocalDateTime.now());
    }

    private static KnowledgeChunkHit hit(long chunkId, long docId, int chunkIndex, String title, String sectionPath,
                                         String content, double score) {
        KnowledgeChunkHit hit = new KnowledgeChunkHit();
        hit.setChunkId(chunkId);
        hit.setDocId(docId);
        hit.setChunkIndex(chunkIndex);
        hit.setTitle(title);
        hit.setSectionPath(sectionPath);
        hit.setContent(content);
        hit.setScore(score);
        return hit;
    }

    private static void assertFault(Class<? extends RuntimeException> type, String expectedKey,
                                    Executable executable) {
        RuntimeException ex = assertThrows(type, executable);
        assertEquals(expectedKey, ex.getMessage());
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
