package com.youyu.ai.application.service;

import com.youyu.ai.application.config.EvaluationProperties;
import com.youyu.ai.application.dto.KnowledgeEvaluationStartRequest;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationReport;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeEvaluationRun;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.repository.KnowledgeEvaluationRunRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端评测服务单测：不连数据库、不调用模型，只验证编排边界与终态写回。
 */
class KnowledgeEvaluationRunServiceTest {

    private KnowledgeEvaluationRunRepository runRepository;
    private AiKnowledgeDocRepository docRepository;
    private AiKnowledgeBaseRepository baseRepository;
    private ModelCatalog modelCatalog;
    private KnowledgeEvaluationEngine engine;
    private KnowledgeEvaluationRunService service;
    private EvaluationProperties properties;
    private KnowledgeEvaluationSuite suite;

    @BeforeEach
    void setUp() {
        runRepository = mock(KnowledgeEvaluationRunRepository.class);
        docRepository = mock(AiKnowledgeDocRepository.class);
        baseRepository = mock(AiKnowledgeBaseRepository.class);
        modelCatalog = mock(ModelCatalog.class);
        engine = mock(KnowledgeEvaluationEngine.class);
        properties = new EvaluationProperties();
        service = new KnowledgeEvaluationRunService();
        ReflectionTestUtils.setField(service, "runRepository", runRepository);
        ReflectionTestUtils.setField(service, "docRepository", docRepository);
        ReflectionTestUtils.setField(service, "baseRepository", baseRepository);
        ReflectionTestUtils.setField(service, "modelCatalog", modelCatalog);
        ReflectionTestUtils.setField(service, "engine", engine);
        ReflectionTestUtils.setField(service, "properties", properties);
        suite = KnowledgeEvaluationSuite.loadBuiltin("policy-v1");
    }

    @Test
    void startRejectsDocumentWhoseHashDoesNotMatchSuite() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(readyDoc("ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff")));
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        KnowledgeEvaluationStartRequest request = request(1L, "policy-v1", null);
        assertThrows(BusinessFaultException.class, () -> service.start(request));
        verify(runRepository, never()).save(any());
    }

    @Test
    void startPersistsNormalizedSuiteAndDefaultsToAllMode() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(readyDoc(suite.sourceSha256())));
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        when(runRepository.save(any())).thenReturn(88L);

        var result = service.start(request(1L, "policy-v1", null));
        ArgumentCaptor<KnowledgeEvaluationRun> captor = ArgumentCaptor.forClass(KnowledgeEvaluationRun.class);
        verify(runRepository).save(captor.capture());
        KnowledgeEvaluationRun saved = captor.getValue();
        assertEquals(88L, result.id());
        assertEquals(KnowledgeEvaluationRun.STATUS_PENDING, saved.getStatus());
        assertEquals("all", saved.getMode());
        assertEquals(40, saved.getProgressTotal());
        assertEquals(suite.suiteSha256(), saved.getSuiteSha256());
        assertEquals(suite.canonicalJson(), saved.getSuiteJson());
    }

    @Test
    void startSupportsSelectedKnowledgeBasesWithoutDocument() {
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        when(baseRepository.findById(1L)).thenReturn(Optional.of(AiKnowledgeBase.restore(1L, "库A", null, "PUBLIC", 1L, null, null)));
        when(baseRepository.findById(2L)).thenReturn(Optional.of(AiKnowledgeBase.restore(2L, "库B", null, "RESTRICTED", 1L, null, null)));
        when(docRepository.findSummariesByKbIds(List.of(1L, 2L))).thenReturn(List.of(readyDoc(suite.sourceSha256())));
        when(runRepository.save(any())).thenReturn(99L);

        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setKbIds(List.of(1L, 2L));
        request.setSuiteVersion("policy-v1");
        service.start(request);

        ArgumentCaptor<KnowledgeEvaluationRun> captor = ArgumentCaptor.forClass(KnowledgeEvaluationRun.class);
        verify(runRepository).save(captor.capture());
        KnowledgeEvaluationRun saved = captor.getValue();
        assertEquals(KnowledgeEvaluationRun.SCOPE_KB, saved.getScopeType());
        assertNull(saved.getDocId());
        assertEquals("[1,2]", saved.getScopeJson());
        assertTrue(saved.getDocTitle().contains("知识库：库A、库B"));
    }

    @Test
    void startTruncatesLongKnowledgeBaseLabelForDocTitleColumn() {
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        String nameA = "A".repeat(100);
        String nameB = "B".repeat(100);
        when(baseRepository.findById(1L)).thenReturn(Optional.of(AiKnowledgeBase.restore(1L, nameA, null, "PUBLIC", 1L, null, null)));
        when(baseRepository.findById(2L)).thenReturn(Optional.of(AiKnowledgeBase.restore(2L, nameB, null, "PUBLIC", 1L, null, null)));
        when(docRepository.findSummariesByKbIds(List.of(1L, 2L))).thenReturn(List.of(readyDoc(suite.sourceSha256())));
        when(runRepository.save(any())).thenReturn(101L);

        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setKbIds(List.of(1L, 2L));
        request.setSuiteVersion("policy-v1");
        service.start(request);

        ArgumentCaptor<KnowledgeEvaluationRun> captor = ArgumentCaptor.forClass(KnowledgeEvaluationRun.class);
        verify(runRepository).save(captor.capture());
        KnowledgeEvaluationRun saved = captor.getValue();
        assertEquals(200, saved.getDocTitle().length());
        assertEquals(200, saved.getName().length());
    }

    @Test
    void startDefaultsToAllKnowledgeBasesWhenNoScopeGiven() {
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        when(docRepository.findAllSummaries()).thenReturn(List.of(readyDoc(suite.sourceSha256())));
        when(runRepository.save(any())).thenReturn(100L);

        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setSuiteVersion("policy-v1");
        service.start(request);

        ArgumentCaptor<KnowledgeEvaluationRun> captor = ArgumentCaptor.forClass(KnowledgeEvaluationRun.class);
        verify(runRepository).save(captor.capture());
        KnowledgeEvaluationRun saved = captor.getValue();
        assertEquals(KnowledgeEvaluationRun.SCOPE_ALL, saved.getScopeType());
        assertNull(saved.getDocId());
        assertNull(saved.getScopeJson());
        assertEquals("全部知识库", saved.getDocTitle());
    }

    @Test
    void startRequestRejectsEmptyKbIdsInsteadOfTreatingAsAll() {
        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setKbIds(List.of());
        request.setSuiteVersion("policy-v1");
        assertThrows(ClientFaultException.class, request::validate);
    }

    @Test
    void startRequestRejectsInternalSmokeMode() {
        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setSuiteVersion("policy-v1");
        request.setMode("smoke");
        assertThrows(ClientFaultException.class, request::validate);
    }

    @Test
    void startRejectsUnknownCaseId() {
        when(docRepository.findById(1L)).thenReturn(Optional.of(readyDoc(suite.sourceSha256())));
        AiModelConfig model = embedding();
        when(modelCatalog.findEnabledEmbedding()).thenReturn(Optional.of(model));
        KnowledgeEvaluationStartRequest request = request(1L, "policy-v1", null);
        request.setCaseIds(List.of("not-exists"));
        assertThrows(BusinessFaultException.class, () -> service.start(request));
    }

    @Test
    void executeMarksSuccessWhenEngineReportCompleted() {
        KnowledgeEvaluationRun running = runningRun();
        when(runRepository.findById(10L)).thenReturn(Optional.of(running));
        KnowledgeEvaluationReport report = new KnowledgeEvaluationReport(Map.of("completed", true),
                List.of(), suite.cases(), List.of(), Map.of());
        when(engine.run(any())).thenReturn(report);
        service.execute(10L);
        verify(runRepository).markSuccess(eq(10L), any(), any(), any(LocalDateTime.class));
    }

    @Test
    void executeMarksFailedWhenEngineReportIncomplete() {
        KnowledgeEvaluationRun running = runningRun();
        when(runRepository.findById(10L)).thenReturn(Optional.of(running));
        KnowledgeEvaluationReport report = new KnowledgeEvaluationReport(
                Map.of("completed", false, "fatalErrorMessage", "basics meta unavailable"),
                List.of(), suite.cases(), List.of(), Map.of());
        when(engine.run(any())).thenReturn(report);
        service.execute(10L);
        verify(runRepository).markFailed(eq(10L), eq("basics meta unavailable"), any(), any(),
                any(LocalDateTime.class));
    }

    private KnowledgeEvaluationStartRequest request(Long docId, String suiteVersion, String suiteJson) {
        KnowledgeEvaluationStartRequest request = new KnowledgeEvaluationStartRequest();
        request.setDocId(docId);
        request.setSuiteVersion(suiteVersion);
        request.setSuiteJson(suiteJson);
        return request;
    }

    private AiKnowledgeDoc readyDoc(String hash) {
        return AiKnowledgeDoc.restore(1L, 1L, "示例政策", "policy.md", "file-1", "md", 10, hash,
                AiKnowledgeDoc.STATUS_READY, 18, null, null, "siliconflow:BAAI/bge-m3", "raw", "chunk-hash",
                false, null, null, new KnowledgeChunkParams(400, 500, 60, 50), 0, 0, 1L, null);
    }

    private AiModelConfig embedding() {
        AiModelConfig model = mock(AiModelConfig.class);
        when(model.embeddingModelKey()).thenReturn("siliconflow:BAAI/bge-m3");
        return model;
    }

    private KnowledgeEvaluationRun runningRun() {
        return KnowledgeEvaluationRun.restore(10L, "示例政策 · all · policy-v1", 1L, "示例政策",
                KnowledgeEvaluationRun.SCOPE_DOC, null,
                suite.version(), suite.suiteSha256(), suite.sourceSha256(), "all", suite.canonicalJson(), null,
                KnowledgeEvaluationRun.STATUS_RUNNING, 0, 40, null, null, null,
                LocalDateTime.now(), null, LocalDateTime.now());
    }
}