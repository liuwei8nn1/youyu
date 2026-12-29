package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.KnowledgeEvaluationRun;
import com.youyu.ai.infrastructure.persistence.entity.AiEvaluationRunDO;

/**
 * 评测运行记录 领域模型 ↔ 持久化对象 转换。
 */
public final class KnowledgeEvaluationConverter {

    private KnowledgeEvaluationConverter() {
    }

    public static KnowledgeEvaluationRun toRun(AiEvaluationRunDO entity) {
        if (entity == null) {
            return null;
        }
        return KnowledgeEvaluationRun.restore(entity.getId(), entity.getName(), entity.getDocId(),
                entity.getDocTitle(), entity.getScopeType(), entity.getScopeJson(),
                entity.getSuiteVersion(), entity.getSuiteSha256(), entity.getSourceSha256(),
                entity.getMode(), entity.getSuiteJson(), entity.getCaseIdsJson(), entity.getStatus(),
                entity.getProgressCurrent() == null ? 0 : entity.getProgressCurrent(),
                entity.getProgressTotal() == null ? 0 : entity.getProgressTotal(),
                entity.getSummaryJson(), entity.getReportJson(), entity.getErrorMessage(), entity.getStartedAt(),
                entity.getFinishedAt(), entity.getCreateTime());
    }

    public static AiEvaluationRunDO toRunDO(KnowledgeEvaluationRun run) {
        AiEvaluationRunDO entity = new AiEvaluationRunDO();
        entity.setId(run.getId());
        entity.setName(run.getName());
        entity.setDocId(run.getDocId());
        entity.setDocTitle(run.getDocTitle());
        entity.setScopeType(run.getScopeType());
        entity.setScopeJson(run.getScopeJson());
        entity.setSuiteVersion(run.getSuiteVersion());
        entity.setSuiteSha256(run.getSuiteSha256());
        entity.setSourceSha256(run.getSourceSha256());
        entity.setMode(run.getMode());
        entity.setSuiteJson(run.getSuiteJson());
        entity.setCaseIdsJson(run.getCaseIdsJson());
        entity.setStatus(run.getStatus());
        entity.setProgressCurrent(run.getProgressCurrent());
        entity.setProgressTotal(run.getProgressTotal());
        entity.setSummaryJson(run.getSummaryJson());
        entity.setReportJson(run.getReportJson());
        entity.setErrorMessage(run.getErrorMessage());
        entity.setStartedAt(run.getStartedAt());
        entity.setFinishedAt(run.getFinishedAt());
        return entity;
    }
}