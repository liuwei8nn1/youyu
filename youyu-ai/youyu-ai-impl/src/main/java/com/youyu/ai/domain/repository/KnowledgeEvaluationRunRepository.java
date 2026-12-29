package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.KnowledgeEvaluationRun;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 知识库评测运行记录仓储端口。
 */
public interface KnowledgeEvaluationRunRepository {

    Long save(KnowledgeEvaluationRun run);

    Optional<KnowledgeEvaluationRun> findById(Long id);

    /** 列表页只查摘要列，不加载体积较大的用例/报告 JSON。 */
    List<KnowledgeEvaluationRun> findRecentSummaries(int limit);

    /** 原子认领 PENDING 运行并置 RUNNING；多实例安全由 FOR UPDATE SKIP LOCKED + 状态 CAS 保证。 */
    List<Long> claimPending(int limit, LocalDateTime now);

    int updateProgress(Long id, int current, int total, LocalDateTime now);

    int markSuccess(Long id, String summaryJson, String reportJson, LocalDateTime now);

    int markFailed(Long id, String errorMessage, String summaryJson, String reportJson, LocalDateTime now);
}