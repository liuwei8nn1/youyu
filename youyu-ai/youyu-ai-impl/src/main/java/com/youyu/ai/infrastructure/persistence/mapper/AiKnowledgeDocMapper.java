package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocDO;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocTitleDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识库资料 Mapper：认领 / 状态流转 / 进度更新走带状态条件的原生 SQL（注解），通用 CRUD 由 BaseDao 提供。
 * <p>
 * 所有状态迁移都带原状态条件（CAS）：手动停止后 worker 的进度更新、失败恢复、提交 READY 都不会覆盖已停止的状态。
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

    @Select("""
            SELECT status FROM yy_ai_knowledge_doc
            WHERE id = #{id} AND delete_time = 0
            """)
    String selectStatus(@Param("id") Long id);

    @Update("""
            <script>
            UPDATE yy_ai_knowledge_doc
            SET status = 'PROCESSING', update_time = #{now}, error_code = NULL,
                processed_chunks = 0, total_chunks = 0
            WHERE delete_time = 0 AND status = 'PENDING' AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int markProcessing(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET processed_chunks = #{processed}, total_chunks = #{total}, update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int updateProgress(@Param("id") Long id, @Param("processed") int processed, @Param("total") int total,
                       @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = CASE WHEN chunk_count > 0 THEN 'READY' ELSE 'FAILED' END,
                error_code = #{errorCode},
                reparse_requested = 0,
                processed_chunks = 0,
                total_chunks = 0,
                update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int recoverOnFailure(@Param("id") Long id, @Param("errorCode") String errorCode,
                         @Param("now") LocalDateTime now);

    /** 手动停止：有旧切片恢复 READY（不记失败码），否则 FAILED(CANCELLED)；已不在 PROCESSING 则 0 行 */
    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = CASE WHEN chunk_count > 0 THEN 'READY' ELSE 'FAILED' END,
                error_code = CASE WHEN chunk_count > 0 THEN NULL ELSE 'CANCELLED' END,
                reparse_requested = 0,
                processed_chunks = 0,
                total_chunks = 0,
                update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int markStopped(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'READY',
                chunk_count = #{chunkCount},
                embedding_model = #{embeddingModel},
                error_code = NULL,
                raw_text = #{rawText},
                chunk_config_hash = #{chunkConfigHash},
                reparse_requested = 0,
                processed_chunks = #{chunkCount},
                total_chunks = #{chunkCount},
                update_time = #{now}
            WHERE id = #{id} AND status = 'PROCESSING' AND delete_time = 0
            """)
    int markReady(@Param("id") Long id, @Param("chunkCount") int chunkCount,
                  @Param("embeddingModel") String embeddingModel, @Param("rawText") String rawText,
                  @Param("chunkConfigHash") String chunkConfigHash, @Param("now") LocalDateTime now);

    /** 重新处理：按现状分支（只重算向量 / 用 raw_text 重切），不强制回源解析 */
    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, reparse_requested = 0,
                processed_chunks = 0, total_chunks = 0, update_time = #{now}
            WHERE id = #{id} AND status IN ('READY', 'FAILED') AND delete_time = 0
            """)
    int markPending(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** 重解析：置 PENDING + reparse_requested=1，处理链路强制回源文件重新归一化 */
    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, reparse_requested = 1,
                processed_chunks = 0, total_chunks = 0, update_time = #{now}
            WHERE id = #{id} AND status IN ('READY', 'FAILED') AND delete_time = 0
            """)
    int markPendingForReparse(@Param("id") Long id, @Param("now") LocalDateTime now);

    /**
     * 修改切块参数并重新切块：覆盖文档级有效参数、清空 TXT maxTokens 快捷项；保留旧 chunk_config_hash，
     * 处理链路对比指纹不一致后用 raw_text（为空则回源文件）重切并重新向量化。
     */
    @Update("""
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, reparse_requested = 0,
                target_chars = #{targetChars}, max_chars = #{maxChars},
                overlap_chars = #{overlapChars}, min_chars = #{minChars},
                max_tokens = NULL,
                processed_chunks = 0, total_chunks = 0, update_time = #{now}
            WHERE id = #{id} AND status IN ('READY', 'FAILED') AND delete_time = 0
            """)
    int markPendingForChunkConfig(@Param("id") Long id, @Param("targetChars") int targetChars,
                                  @Param("maxChars") int maxChars, @Param("overlapChars") int overlapChars,
                                  @Param("minChars") int minChars, @Param("now") LocalDateTime now);

    /**
     * 每个知识库最多取 limitPerKb 条 READY 资料标题（SQL 层按库窗口限量，规划清单展示用）。
     * 只投影 kb_id + title，返回独立轻量对象，不经过完整资料转换器。
     */
    @Select("""
            <script>
            SELECT kb_id, title FROM (
                SELECT kb_id, title,
                       ROW_NUMBER() OVER (PARTITION BY kb_id ORDER BY update_time DESC, id DESC) AS rn
                FROM yy_ai_knowledge_doc
                WHERE delete_time = 0 AND status = 'READY'
                  AND title IS NOT NULL AND title &lt;&gt; ''
                  AND kb_id IN
                  <foreach collection="kbIds" item="kbId" open="(" separator="," close=")">#{kbId}</foreach>
            ) t WHERE rn &lt;= #{limitPerKb}
            </script>
            """)
    List<AiKnowledgeDocTitleDO> selectReadyTitlesByKbIds(@Param("kbIds") List<Long> kbIds,
                                                         @Param("limitPerKb") int limitPerKb);

    @Update("""
            <script>
            UPDATE yy_ai_knowledge_doc
            SET status = 'PENDING', error_code = NULL, reparse_requested = 0,
                processed_chunks = 0, total_chunks = 0, update_time = #{now}
            WHERE delete_time = 0 AND status IN ('READY', 'FAILED') AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int markPendingBatch(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);

    /** 物理删除评测临时资料：必须 id + 专用 file_id 同时匹配。 */
    @org.apache.ibatis.annotations.Delete("""
            DELETE FROM yy_ai_knowledge_doc WHERE id = #{id} AND file_id = #{fileId}
            """)
    int deleteEvaluationFixture(@Param("id") Long id, @Param("fileId") String fileId);

}