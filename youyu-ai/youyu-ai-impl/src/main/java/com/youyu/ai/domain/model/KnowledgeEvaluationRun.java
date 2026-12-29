package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 知识库评测运行记录（领域模型），事实源 {@code yy_ai_evaluation_run}。
 * <p>
 * 状态机：PENDING → RUNNING → SUCCESS / FAILED；评测卡片保存规范化后的用例 JSON 和报告 JSON，
 * 失败也保留已完成部分，便于管理端排错与复盘。
 */
@Getter
public class KnowledgeEvaluationRun {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_RUNNING = "RUNNING";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    /** 评测范围：单篇文档 / 一个或多个知识库 / 全部 READY 资料 */
    public static final String SCOPE_DOC = "DOC";
    public static final String SCOPE_KB = "KB";
    public static final String SCOPE_ALL = "ALL";

    private Long id;
    private String name;
    private Long docId;
    private String docTitle;
    /** DOC / KB / ALL */
    private String scopeType;
    /** KB 范围时为 kbIds 的 JSON 数组；其余为空 */
    private String scopeJson;
    private String suiteVersion;
    private String suiteSha256;
    private String sourceSha256;
    private String mode;
    private String suiteJson;
    /** 本次选中的用例 ID JSON 数组；空表示全部用例 */
    private String caseIdsJson;
    private String status;
    private int progressCurrent;
    private int progressTotal;
    private String summaryJson;
    private String reportJson;
    private String errorMessage;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createTime;

    private KnowledgeEvaluationRun() {
    }

    public static KnowledgeEvaluationRun create(String name, Long docId, String docTitle, String scopeType,
                                                String scopeJson, String suiteVersion, String suiteSha256,
                                                String sourceSha256, String mode, String suiteJson,
                                                String caseIdsJson, int progressTotal) {
        KnowledgeEvaluationRun run = new KnowledgeEvaluationRun();
        run.name = name;
        run.docId = docId;
        run.docTitle = docTitle;
        run.scopeType = scopeType;
        run.scopeJson = scopeJson;
        run.suiteVersion = suiteVersion;
        run.suiteSha256 = suiteSha256;
        run.sourceSha256 = sourceSha256;
        run.mode = mode;
        run.suiteJson = suiteJson;
        run.caseIdsJson = caseIdsJson;
        run.status = STATUS_PENDING;
        run.progressCurrent = 0;
        run.progressTotal = Math.max(0, progressTotal);
        return run;
    }

    public static KnowledgeEvaluationRun restore(Long id, String name, Long docId, String docTitle,
                                                 String scopeType, String scopeJson,
                                                 String suiteVersion, String suiteSha256, String sourceSha256,
                                                 String mode, String suiteJson, String caseIdsJson, String status,
                                                 int progressCurrent, int progressTotal, String summaryJson,
                                                 String reportJson, String errorMessage, LocalDateTime startedAt,
                                                 LocalDateTime finishedAt, LocalDateTime createTime) {
        KnowledgeEvaluationRun run = new KnowledgeEvaluationRun();
        run.id = id;
        run.name = name;
        run.docId = docId;
        run.docTitle = docTitle;
        run.scopeType = scopeType;
        run.scopeJson = scopeJson;
        run.suiteVersion = suiteVersion;
        run.suiteSha256 = suiteSha256;
        run.sourceSha256 = sourceSha256;
        run.mode = mode;
        run.suiteJson = suiteJson;
        run.caseIdsJson = caseIdsJson;
        run.status = status;
        run.progressCurrent = progressCurrent;
        run.progressTotal = progressTotal;
        run.summaryJson = summaryJson;
        run.reportJson = reportJson;
        run.errorMessage = errorMessage;
        run.startedAt = startedAt;
        run.finishedAt = finishedAt;
        run.createTime = createTime;
        return run;
    }
}