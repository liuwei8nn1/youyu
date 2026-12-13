package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.ai.infrastructure.persistence.entity.AiUsageStatsDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

/**
 * AI 用量统计 Mapper：聚合 SQL 走注解，其余通用能力由 {@link BaseDao} 提供。
 * <p>
 * 统计表是派生数据，采用「先删当天、再整段重算」，所以没有 ON DUPLICATE KEY 的覆盖遗漏问题，
 * 也不依赖增量水位。
 */
@Mapper
public interface AiUsageStatsMapper extends BaseDao<AiUsageStatsDO> {

    /** 删除某天的聚合结果（派生数据物理删除，重算即重建） */
    @Delete("DELETE FROM " + AiUsageStatsDO.TABLE + " WHERE stat_date = #{date}")
    int deleteByDate(@Param("date") LocalDate date);

    /**
     * 按 user × scene 重算某天。
     * <p>
     * 审计列显式写 0 / NOW()：这是原生聚合 SQL，不经过框架的自动填充。
     * <p>
     * {@code call_count} 只数**终态**（0 失败 / 1 成功 / 3 部分）：流式开流前插入的 RUNNING(2)
     * 是临时态，算进去会让当天的总数虚高；{@code success_count} / {@code fail_count} 仍按 1 / 0 取，
     * 因此「总数 ≥ 成功 + 失败」，差额是部分成功（有产出但被中断）——这是刻意保留的三段关系。
     */
    @Insert("""
            INSERT INTO """ + AiUsageStatsDO.TABLE + """
                (user_id, scene_code, stat_date, call_count, success_count, fail_count,
                 prompt_tokens, completion_tokens, total_tokens, cost_micros, total_processing_time_ms,
                 create_time, update_time, create_by, update_by)
            SELECT user_id, scene_code, #{date},
                   COALESCE(SUM(status IN (0, 1, 3)), 0),
                   COALESCE(SUM(status = 1), 0),
                   COALESCE(SUM(status = 0), 0),
                   COALESCE(SUM(prompt_tokens), 0),
                   COALESCE(SUM(completion_tokens), 0),
                   COALESCE(SUM(total_tokens), 0),
                   COALESCE(SUM(cost_micros), 0),
                   COALESCE(SUM(processing_time_ms), 0),
                   NOW(), NOW(), 0, 0
            FROM """ + AiCallRecordDO.TABLE + """
            WHERE create_time >= #{date}
              AND create_time < DATE_ADD(#{date}, INTERVAL 1 DAY)
            GROUP BY user_id, scene_code
            """)
    int rebuildByDate(@Param("date") LocalDate date);
}
