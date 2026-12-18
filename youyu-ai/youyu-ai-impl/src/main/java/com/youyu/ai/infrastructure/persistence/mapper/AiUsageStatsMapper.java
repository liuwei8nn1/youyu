package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiUsageStatsDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

/**
 * AI 用量统计 Mapper：聚合 SQL 走注解，其余通用能力由 {@link BaseDao} 提供。
 * <p>
 * 统计表是派生数据，采用「先删当天、再整段重算」，不依赖 upsert 覆盖，
 * 也不依赖增量水位。
 */
@Mapper
public interface AiUsageStatsMapper extends BaseDao<AiUsageStatsDO> {

    /**
     * 按 user × scene 重算某天。
     * <p>
     * 审计列显式写 0 / CURRENT_TIMESTAMP：这是原生聚合 SQL，不经过框架的自动填充。
     * <p>
     * 日期区间由调用方传 {@code [date, nextDate)}：应用层算边界，SQL 里不写数据库日期加减函数。
     * 条件聚合用标准 {@code COUNT(*) FILTER (WHERE ...)}（不依赖 boolean 转数值）。
     * <p>
     * {@code call_count} 只数**终态**（0 失败 / 1 成功 / 3 部分）：流式开流前插入的 RUNNING(2)
     * 是临时态，算进去会让当天的总数虚高；{@code success_count} / {@code fail_count} 仍按 1 / 0 取，
     * 因此「总数 ≥ 成功 + 失败」，差额是部分成功（有产出但被中断）——这是刻意保留的三段关系。
     */
    @Insert("""
            INSERT INTO yy_ai_usage_stats
                (user_id, scene_code, stat_date, call_count, success_count, fail_count,
                 prompt_tokens, completion_tokens, total_tokens, cost_micros, total_processing_time_ms,
                 create_time, update_time, create_by, update_by)
            SELECT t.user_id, t.scene_code, #{date},
                   COUNT(*) FILTER (WHERE t.status IN (0, 1, 3)),
                   COUNT(*) FILTER (WHERE t.status = 1),
                   COUNT(*) FILTER (WHERE t.status = 0),
                   COALESCE(SUM(t.prompt_tokens), 0),
                   COALESCE(SUM(t.completion_tokens), 0),
                   COALESCE(SUM(t.total_tokens), 0),
                   COALESCE(SUM(t.cost_micros), 0),
                   COALESCE(SUM(t.processing_time_ms), 0),
                   CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0, 0
            FROM yy_ai_call_record t
            WHERE t.create_time >= #{date} AND t.create_time < #{nextDate}
            GROUP BY t.user_id, t.scene_code
            """)
    int rebuildByDate(@Param("date") LocalDate date, @Param("nextDate") LocalDate nextDate);
}