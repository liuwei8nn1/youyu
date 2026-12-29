package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.youyu.ai.domain.model.KnowledgeEvaluationRun;
import com.youyu.ai.domain.repository.KnowledgeEvaluationRunRepository;
import com.youyu.ai.infrastructure.persistence.converter.KnowledgeEvaluationConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiEvaluationRunDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiEvaluationRunMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 评测运行记录仓储实现。
 */
@Repository
public class KnowledgeEvaluationRunRepositoryImpl
        extends BaseRepositoryImpl<AiEvaluationRunDO, AiEvaluationRunMapper, Long>
        implements KnowledgeEvaluationRunRepository {

    private static final String[] SUMMARY_COLUMNS = {
            "id", "name", "doc_id", "doc_title", "scope_type", "scope_json",
            "suite_version", "suite_sha256", "source_sha256", "mode",
            "case_ids_json", "status", "progress_current", "progress_total", "summary_json", "error_message",
            "started_at", "finished_at", "create_time", "update_time", "create_by", "update_by"
    };

    @Override
    public Long save(KnowledgeEvaluationRun run) {
        AiEvaluationRunDO entity = KnowledgeEvaluationConverter.toRunDO(run);
        super.save(entity);
        return entity.getId();
    }

    @Override
    public Optional<KnowledgeEvaluationRun> findById(Long id) {
        return Optional.ofNullable(KnowledgeEvaluationConverter.toRun(get(id)));
    }

    @Override
    public List<KnowledgeEvaluationRun> findRecentSummaries(int limit) {
        List<AiEvaluationRunDO> list = baseDao.selectList(new QueryWrapper<AiEvaluationRunDO>()
                .select(SUMMARY_COLUMNS)
                .orderByDesc("id")
                .last("LIMIT " + Math.max(1, limit)));
        return list.stream().map(KnowledgeEvaluationConverter::toRun).toList();
    }

    @Override
    @Transactional
    public List<Long> claimPending(int limit, LocalDateTime now) {
        if (limit <= 0) {
            return List.of();
        }
        List<Long> ids = baseDao.lockPendingIds(limit);
        if (!ids.isEmpty()) {
            baseDao.markRunning(ids, now);
        }
        return ids;
    }

    @Override
    public int updateProgress(Long id, int current, int total, LocalDateTime now) {
        return baseDao.updateProgress(id, current, total, now);
    }

    @Override
    public int markSuccess(Long id, String summaryJson, String reportJson, LocalDateTime now) {
        return baseDao.markSuccess(id, summaryJson, reportJson, now);
    }

    @Override
    public int markFailed(Long id, String errorMessage, String summaryJson, String reportJson, LocalDateTime now) {
        return baseDao.markFailed(id, errorMessage, summaryJson, reportJson, now);
    }
}