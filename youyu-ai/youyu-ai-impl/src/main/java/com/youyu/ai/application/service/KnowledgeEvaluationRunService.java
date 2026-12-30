package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.config.EvaluationProperties;
import com.youyu.ai.application.dto.KnowledgeEvaluationStartRequest;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationReport;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite;
import com.youyu.ai.domain.evaluation.KnowledgeEvaluationSuite.Case;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.KnowledgeEvaluationRun;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.repository.KnowledgeEvaluationRunRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationRunVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationStartVO;
import com.youyu.ai.interfaces.vo.KnowledgeEvaluationSuiteVO;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.util.JacksonJsonUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 管理端评测运行服务：入参/资料预检、落库排队、异步执行与报告查询。
 * <p>
 * 真正执行交给 {@link KnowledgeEvaluationEngine}；这里只做管理端编排与持久化，方便后续换入口继续复用引擎。
 */
@Slf4j
@Service
public class KnowledgeEvaluationRunService {

    /** 管理端评测支持的运行模式；不含 CLI/引擎内部使用的 smoke 模式。 */
    public static final List<String> SUPPORTED_MODES = List.of("all", "retrieval", "planned", "chat");

    @Resource
    private KnowledgeEvaluationRunRepository runRepository;

    @Resource
    private AiKnowledgeDocRepository docRepository;

    @Resource
    private AiKnowledgeBaseRepository baseRepository;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private KnowledgeEvaluationEngine engine;

    @Resource
    private EvaluationProperties properties;

    // ==================== 管理端接口 ====================

    public List<KnowledgeEvaluationSuiteVO> listSuites() {
        List<KnowledgeEvaluationSuiteVO> result = new ArrayList<>();
        for (String version : KnowledgeEvaluationSuite.BUILTIN_VERSIONS) {
            KnowledgeEvaluationSuite suite = KnowledgeEvaluationSuite.loadBuiltin(version);
            result.add(new KnowledgeEvaluationSuiteVO(suite.version(), suite.source(), suite.sourceSha256(),
                    suite.cases().size()));
        }
        return result;
    }

    public List<KnowledgeEvaluationRunVO> listRuns() {
        return runRepository.findRecentSummaries(properties.getListLimit()).stream()
                .map(run -> fill(new KnowledgeEvaluationRunVO(), run))
                .map(KnowledgeEvaluationRunVO.class::cast)
                .toList();
    }

    public KnowledgeEvaluationDetailVO detail(Long id) {
        KnowledgeEvaluationRun run = requireRun(id);
        KnowledgeEvaluationDetailVO vo = fill(new KnowledgeEvaluationDetailVO(), run);
        if (StringUtils.hasText(run.getReportJson())) {
            vo.setReport(JacksonJsonUtil.toMap(run.getReportJson()));
        }
        return vo;
    }

    /**
     * 创建评测任务：范围支持单篇资料（docId）/ 一个或多个知识库（kbIds）/ 全部知识库（都不传）。
     * 单文档评测仍要求 READY、非 stale、内容指纹与 suite.sourceSha256 一致；知识库 / 全库范围要求范围内至少有一篇 READY 资料。
     */
    public KnowledgeEvaluationStartVO start(KnowledgeEvaluationStartRequest request) {
        String mode = normalizeMode(request.getMode());
        AiModelConfig embedding = modelCatalog.findEnabledEmbedding()
                .orElseThrow(() -> BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_ERROR_EMBED_NOT_CONFIGURED));
        KnowledgeEvaluationSuite suite = resolveSuite(request);
        List<String> caseIds = validateCaseIds(suite, request.getCaseIds());
        ScopePlan scope = resolveScope(request, suite, embedding);
        String caseIdsJson = caseIds == null ? null : JacksonJsonUtil.toJson(caseIds);
        int progressTotal = caseIds == null ? suite.cases().size() : caseIds.size();
        String name = truncate(scope.label() + " · " + mode + " · " + suite.version(), 200);
        KnowledgeEvaluationRun run = KnowledgeEvaluationRun.create(name, scope.docId(), truncate(scope.label(), 200),
                scope.scopeType(), scope.scopeJson(), suite.version(), suite.suiteSha256(), suite.sourceSha256(),
                mode, suite.canonicalJson(), caseIdsJson, progressTotal);
        Long id = runRepository.save(run);
        log.info("知识库评测任务已创建: runId={}, scopeType={}, docId={}, kbIds={}, suite={}, mode={}, cases={}",
                id, scope.scopeType(), scope.docId(), request.getKbIds(), suite.version(), mode, progressTotal);
        return new KnowledgeEvaluationStartVO(id, KnowledgeEvaluationRun.STATUS_PENDING);
    }

    private ScopePlan resolveScope(KnowledgeEvaluationStartRequest request, KnowledgeEvaluationSuite suite,
                                   AiModelConfig embedding) {
        if (request.getDocId() != null) {
            AiKnowledgeDoc doc = docRepository.findById(request.getDocId())
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                            AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND));
            if (!AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus())) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_DOC_NOT_READY);
            }
            if (doc.isStale(embedding.embeddingModelKey())) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_DOC_STALE);
            }
            if (!suite.sourceSha256().equals(doc.getContentHash())) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SOURCE_MISMATCH);
            }
            return new ScopePlan(KnowledgeEvaluationRun.SCOPE_DOC, doc.getId(), doc.getTitle(), null);
        }
        List<Long> kbIds = request.getKbIds();
        if (kbIds != null && !kbIds.isEmpty()) {
            List<Long> distinctIds = new ArrayList<>(new LinkedHashSet<>(kbIds));
            List<String> names = new ArrayList<>();
            for (Long kbId : distinctIds) {
                AiKnowledgeBase base = baseRepository.findById(kbId)
                        .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                                AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND));
                names.add(base.getName());
            }
            boolean hasReadyDoc = docRepository.findSummariesByKbIds(distinctIds).stream()
                    .anyMatch(doc -> AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus()));
            if (!hasReadyDoc) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SCOPE_EMPTY);
            }
            String label = "知识库：" + String.join("、", names);
            return new ScopePlan(KnowledgeEvaluationRun.SCOPE_KB, null, label,
                    JacksonJsonUtil.toJson(distinctIds));
        }
        boolean hasReadyDoc = docRepository.findAllSummaries().stream()
                .anyMatch(doc -> AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus()));
        if (!hasReadyDoc) {
            throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SCOPE_EMPTY);
        }
        return new ScopePlan(KnowledgeEvaluationRun.SCOPE_ALL, null, "全部知识库", null);
    }

    private record ScopePlan(String scopeType, Long docId, String label, String scopeJson) {
    }

    // ==================== 异步任务调用 ====================

    /**
     * 执行一条已认领 RUNNING 的评测运行，并写回成功/失败终态。
     */
    public void execute(Long runId) {
        KnowledgeEvaluationRun run = runRepository.findById(runId).orElse(null);
        if (run == null || !KnowledgeEvaluationRun.STATUS_RUNNING.equals(run.getStatus())) {
            return;
        }
        try {
            KnowledgeEvaluationSuite suite = KnowledgeEvaluationSuite.fromJson(run.getSuiteJson());
            List<String> caseIds = StringUtils.hasText(run.getCaseIdsJson())
                    ? List.of(JacksonJsonUtil.fromJson(run.getCaseIdsJson(), String[].class)) : null;
            List<Long> kbIds = StringUtils.hasText(run.getScopeJson())
                    ? Arrays.asList(JacksonJsonUtil.fromJson(run.getScopeJson(), Long[].class)) : null;
            KnowledgeEvaluationReport report = engine.run(new KnowledgeEvaluationEngine.Request(
                    run.getDocId(), kbIds, suite, run.getMode(), caseIds, properties.getUserId(),
                    false, false, null,
                    (current, total) -> runRepository.updateProgress(runId, current, total, LocalDateTime.now())));
            String summaryJson = JacksonJsonUtil.toJson(report.summary());
            String reportJson = JacksonJsonUtil.toJson(report);
            if (Boolean.TRUE.equals(report.manifest().get("completed"))) {
                boolean hasRowError = report.results().stream().anyMatch(row -> row.error() != null);
                boolean hasCleanupError = report.manifest().keySet().stream()
                        .anyMatch(key -> key.startsWith("cleanupError:"));
                if (hasRowError || hasCleanupError) {
                    log.warn("知识库评测完成但存在执行或清理异常: runId={}, rowError={}, cleanupError={}",
                            runId, hasRowError, hasCleanupError);
                }
                runRepository.markSuccess(runId, summaryJson, reportJson, LocalDateTime.now());
                log.info("知识库评测完成: runId={}, scopeType={}, docId={}, suite={}", runId,
                        run.getScopeType(), run.getDocId(), run.getSuiteVersion());
            } else {
                String error = errorMessage(report.manifest());
                runRepository.markFailed(runId, error, summaryJson, reportJson, LocalDateTime.now());
                log.warn("知识库评测失败: runId={}, error={}", runId, error);
            }
        } catch (Throwable e) {
            log.error("知识库评测执行异常: runId={}", runId, e);
            runRepository.markFailed(runId, truncate(e.getClass().getSimpleName() + ": " + e.getMessage(), 500),
                    null, null, LocalDateTime.now());
        }
    }

    // ==================== 内部辅助 ====================

    private KnowledgeEvaluationSuite resolveSuite(KnowledgeEvaluationStartRequest request) {
        if (StringUtils.hasText(request.getSuiteVersion())) {
            try {
                return KnowledgeEvaluationSuite.loadBuiltin(request.getSuiteVersion());
            } catch (IllegalArgumentException e) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SUITE_INVALID);
            }
        }
        if (!StringUtils.hasText(request.getSuiteJson())) {
            throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SUITE_REQUIRED);
        }
        try {
            return KnowledgeEvaluationSuite.fromJson(request.getSuiteJson());
        } catch (RuntimeException e) {
            log.warn("自定义评测用例 JSON 不合法: {}", e.getMessage());
            throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_SUITE_INVALID);
        }
    }

    private List<String> validateCaseIds(KnowledgeEvaluationSuite suite, List<String> requested) {
        if (requested == null || requested.isEmpty()) {
            return null;
        }
        Set<String> available = new LinkedHashSet<>();
        for (Case item : suite.cases()) {
            available.add(item.id());
        }
        Set<String> selected = new LinkedHashSet<>();
        for (String id : requested) {
            if (id == null || !available.contains(id.trim())) {
                throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_CASE_INVALID);
            }
            selected.add(id.trim());
        }
        return List.copyOf(selected);
    }

    private String normalizeMode(String mode) {
        if (!StringUtils.hasText(mode)) {
            return "all";
        }
        String normalized = mode.trim().toLowerCase(java.util.Locale.ROOT);
        if (!SUPPORTED_MODES.contains(normalized)) {
            throw BusinessFaultException.of(AiI18nKey.AI_EVALUATION_MODE_INVALID);
        }
        return normalized;
    }

    private KnowledgeEvaluationRun requireRun(Long id) {
        return runRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_EVALUATION_RUN_NOT_FOUND));
    }

    private <T extends KnowledgeEvaluationRunVO> T fill(T vo, KnowledgeEvaluationRun run) {
        vo.setId(run.getId());
        vo.setName(run.getName());
        vo.setDocId(run.getDocId());
        vo.setDocTitle(run.getDocTitle());
        vo.setScopeType(run.getScopeType());
        vo.setScopeJson(run.getScopeJson());
        vo.setSuiteVersion(run.getSuiteVersion());
        vo.setSuiteSha256(run.getSuiteSha256());
        vo.setSourceSha256(run.getSourceSha256());
        vo.setMode(run.getMode());
        vo.setStatus(run.getStatus());
        vo.setProgressCurrent(run.getProgressCurrent());
        vo.setProgressTotal(run.getProgressTotal());
        vo.setErrorMessage(run.getErrorMessage());
        if (StringUtils.hasText(run.getSummaryJson())) {
            vo.setSummary(JacksonJsonUtil.toMap(run.getSummaryJson()));
        }
        vo.setStartedAt(run.getStartedAt());
        vo.setFinishedAt(run.getFinishedAt());
        vo.setCreateTime(run.getCreateTime());
        return vo;
    }

    private static String errorMessage(Map<String, Object> manifest) {
        Object message = manifest.get("fatalErrorMessage");
        Object type = manifest.get("fatalError");
        return truncate(message != null ? message.toString() : type != null ? type.toString() : "Evaluation failed",
                500);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}