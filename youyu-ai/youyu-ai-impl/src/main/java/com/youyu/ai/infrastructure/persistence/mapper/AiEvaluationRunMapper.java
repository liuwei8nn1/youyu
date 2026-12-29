package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiEvaluationRunDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 评测运行 Mapper：认领、进度与终态更新走带状态条件的原生 SQL。
 */
@Mapper
public interface AiEvaluationRunMapper extends BaseDao<AiEvaluationRunDO> {

    @Select("""
            SELECT id FROM yy_ai_evaluation_run
            WHERE status = 'PENDING'
            ORDER BY id
            LIMIT #{limit}
            FOR UPDATE SKIP LOCKED
            """)
    List<Long> lockPendingIds(@Param("limit") int limit);

    @Update("""
            <script>
            UPDATE yy_ai_evaluation_run
            SET status = 'RUNNING', started_at = #{now}, update_time = #{now},
                progress_current = 0, error_message = NULL
            WHERE status = 'PENDING' AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int markRunning(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_evaluation_run
            SET progress_current = #{current}, progress_total = #{total}, update_time = #{now}
            WHERE id = #{id} AND status = 'RUNNING'
            """)
    int updateProgress(@Param("id") Long id, @Param("current") int current, @Param("total") int total,
                       @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_evaluation_run
            SET status = 'SUCCESS', summary_json = #{summaryJson}, report_json = #{reportJson},
                error_message = NULL, finished_at = #{now}, update_time = #{now}
            WHERE id = #{id} AND status = 'RUNNING'
            """)
    int markSuccess(@Param("id") Long id, @Param("summaryJson") String summaryJson,
                    @Param("reportJson") String reportJson, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_evaluation_run
            SET status = 'FAILED', error_message = #{errorMessage},
                summary_json = COALESCE(#{summaryJson}, summary_json),
                report_json = COALESCE(#{reportJson}, report_json),
                finished_at = #{now}, update_time = #{now}
            WHERE id = #{id} AND status = 'RUNNING'
            """)
    int markFailed(@Param("id") Long id, @Param("errorMessage") String errorMessage,
                   @Param("summaryJson") String summaryJson, @Param("reportJson") String reportJson,
                   @Param("now") LocalDateTime now);
}