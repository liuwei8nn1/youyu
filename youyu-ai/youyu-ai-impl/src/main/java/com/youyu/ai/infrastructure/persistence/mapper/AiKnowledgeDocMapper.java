package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识库资料 Mapper：认领 / 状态流转 / 超时收尾走带状态条件的原生 SQL（注解），通用 CRUD 由 BaseDao 提供。
 */
@Mapper
public interface AiKnowledgeDocMapper extends BaseDao<AiKnowledgeDocDO> {

    @Select("""
            SELECT id FROM yy_ai_knowledge_doc
            WHERE delete_time = 0 AND status = 'PENDING'
            ORDER BY id
            LIMIT #{limit}
            FOR UPDATE SKIP LOCKED
            """)
    List<Long> lockPendingIds(@Param("limit") int limit);

    @Update("""
            <script>
            UPDATE yy_ai_knowledge_doc
            SET status = 'PROCESSING', update_time = #{now}, error_code = NULL
            WHERE delete_time = 0 AND status = 'PENDING' AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int markProcessing(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = CASE WHEN chunk_count > 0 THEN 'READY' ELSE 'FAILED' END,
                error_code = #{errorCode},
                update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int recoverOnFailure(@Param("id") Long id, @Param("errorCode") String errorCode,
                         @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'READY',
                chunk_count = #{chunkCount},
                embedding_model = #{embeddingModel},
                error_code = NULL,
                raw_text = #{rawText},
                chunk_config_hash = #{chunkConfigHash},
                update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int markReady(@Param("id") Long id, @Param("chunkCount") int chunkCount,
                  @Param("embeddingModel") String embeddingModel, @Param("rawText") String rawText,
                  @Param("chunkConfigHash") String chunkConfigHash, @Param("now") LocalDateTime now);

    /** 携带上次失败原因（error_code / raw_text 保留，error_code 成功时才清） */
    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, update_time = #{now}
            WHERE id = #{id} AND status IN ('READY', 'FAILED') AND delete_time = 0
            """)
    int markPending(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("""
            <script>
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, update_time = #{now}
            WHERE delete_time = 0 AND status IN ('READY', 'FAILED') AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int markPendingBatch(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = CASE WHEN chunk_count > 0 THEN 'READY' ELSE 'FAILED' END,
                error_code = 'TIMEOUT',
                update_time = #{now}
            WHERE delete_time = 0 AND status = 'PROCESSING' AND update_time < #{deadline}
            """)
    int reapTimeout(@Param("deadline") LocalDateTime deadline, @Param("now") LocalDateTime now);
}