package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.repository.KnowledgeEvaluationSnapshotRepository;
import jakarta.annotation.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * 评测只读快照仓储实现（跨表查询走只读 SQL）。
 */
@Repository
public class KnowledgeEvaluationSnapshotRepositoryImpl implements KnowledgeEvaluationSnapshotRepository {

    @Resource
    private JdbcTemplate jdbcTemplate;

    @Override
    public long maxCallRecordId() {
        Long value = jdbcTemplate.queryForObject("SELECT coalesce(max(id),0) FROM yy_ai_call_record", Long.class);
        return value == null ? 0L : value;
    }

    @Override
    public Map<String, Object> runLedger(long startId, long userId) {
        return jdbcTemplate.queryForMap("""
                SELECT count(*) AS calls, coalesce(sum(prompt_tokens),0) AS prompt_tokens,
                       coalesce(sum(completion_tokens),0) AS completion_tokens,
                       coalesce(sum(cost_micros),0) AS cost_micros
                FROM yy_ai_call_record WHERE id > ? AND user_id = ?
                """, startId, userId);
    }

    @Override
    public Map<String, Object> findTurn(Long turnId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM yy_ai_turn WHERE id = ?", turnId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    @Override
    public List<Map<String, Object>> listCallRecordsByTurn(Long turnId) {
        return jdbcTemplate.queryForList("""
                SELECT call_type,scene_code,model,status,prompt_tokens,completion_tokens,cost_micros,processing_time_ms
                FROM yy_ai_call_record WHERE turn_id=? ORDER BY id
                """, turnId);
    }

    @Override
    public List<Map<String, Object>> listModels() {
        return jdbcTemplate.queryForList("""
                SELECT m.id,m.model_type,m.model_code,m.enabled,m.config_version,
                       m.input_price_per_1k,m.output_price_per_1k,m.context_window_tokens,
                       m.context_messages,m.summary_enabled,m.max_model_calls_per_run,
                       md5(m.vendor_params) AS vendor_params_fingerprint,
                       p.provider_code,p.vendor,p.config_version AS provider_version,
                       md5(p.vendor_params) AS provider_params_fingerprint,p.timeout_ms,p.max_retries
                FROM yy_ai_model_config m JOIN yy_ai_provider_config p ON p.id=m.provider_id
                WHERE m.delete_time=0 AND p.delete_time=0 ORDER BY m.id
                """);
    }

    @Override
    public List<Map<String, Object>> listRoutes() {
        return jdbcTemplate.queryForList("""
                SELECT scene_code,model_id,temperature,max_tokens,config_version
                FROM yy_ai_scene_route WHERE delete_time=0 ORDER BY scene_code
                """);
    }

    @Override
    public List<Map<String, Object>> listExtensions() {
        return jdbcTemplate.queryForList("""
                SELECT extname,extversion FROM pg_extension
                WHERE extname IN ('vector','pg_search') ORDER BY extname
                """);
    }
}