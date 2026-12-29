package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeChunkDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识库切片 Mapper：批量写入与词项 / 向量检索 SQL 走注解。
 * <p>
 * 检索 SQL 必须显式带 {@code d.delete_time = 0 AND d.status = 'READY' AND d.embedding_model = #{embeddingModel}}：
 * 原生 SQL 不经过 MyBatis-Plus 的逻辑删除插件，也不会自动排除旧模型 / 未就绪资料。
 */
@Mapper
public interface AiKnowledgeChunkMapper extends BaseDao<AiKnowledgeChunkDO> {

    @Insert("""
            <script>
            INSERT INTO yy_ai_knowledge_chunk
                (doc_id, chunk_index, title, section_path, content, search_vector, embedding, create_time)
            VALUES
            <foreach collection="chunks" item="c" separator=",">
                (#{c.docId}, #{c.chunkIndex}, #{c.title}, #{c.sectionPath,jdbcType=VARCHAR},
                 #{c.content},
                 to_tsvector('simple',
                     array_to_string(
                         CAST(
                             coalesce(CAST(#{c.sectionPath,jdbcType=VARCHAR} AS text), '')
                             || ' ' || CAST(#{c.content} AS text)
                             AS pdb.jieba
                         )::text[],
                         ' '
                     )),
                 CAST(#{c.embeddingLiteral} AS vector), CURRENT_TIMESTAMP)
            </foreach>
            </script>
            """)
    int batchInsert(@Param("chunks") List<AiKnowledgeChunkDO> chunks);

    @Delete("DELETE FROM yy_ai_knowledge_chunk WHERE doc_id = #{docId}")
    int deleteByDocId(@Param("docId") Long docId);

    @Select("""
            SELECT id, doc_id, chunk_index, title, section_path, content
            FROM yy_ai_knowledge_chunk
            WHERE doc_id = #{docId}
            ORDER BY chunk_index
            """)
    List<AiKnowledgeChunkDO> listByDocId(@Param("docId") Long docId);

    @Select("""
            SELECT id, doc_id, chunk_index, title, section_path, content
            FROM yy_ai_knowledge_chunk
            WHERE doc_id = #{docId}
            ORDER BY chunk_index
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<AiKnowledgeChunkDO> listPage(@Param("docId") Long docId, @Param("offset") int offset,
                                      @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM yy_ai_knowledge_chunk WHERE doc_id = #{docId}")
    long countByDocId(@Param("docId") Long docId);

    @Select("""
            SELECT id, doc_id, chunk_index, title, section_path, content
            FROM yy_ai_knowledge_chunk
            WHERE doc_id = #{docId} AND chunk_index IN (#{chunkIndex} - 1, #{chunkIndex} + 1)
            ORDER BY chunk_index
            """)
    List<AiKnowledgeChunkDO> listNeighbors(@Param("docId") Long docId, @Param("chunkIndex") int chunkIndex);

    /**
     * TS_RANK 词项通道（PG 原生全文检索 + ts_rank_cd）：search_vector 在 batchInsert 的 INSERT SQL 里用 pdb.jieba 显式计算写入。
     * <p>
     * 词项通道不依赖 embedding 模型（不按 embedding_model 过滤）：模型切换 / 停用后 READY 资料仍可被词项命中，
     * 模型切换只影响向量通道。
     */
    @Select("""
            <script>
            SELECT c.id AS chunk_id, c.doc_id, c.chunk_index, c.title, c.section_path, c.content,
                   ts_rank_cd(c.search_vector, to_tsquery('simple', #{tsQuery})) AS score
            FROM yy_ai_knowledge_chunk c
            JOIN yy_ai_knowledge_doc d ON d.id = c.doc_id
            WHERE d.delete_time = 0
              AND d.status = 'READY'
              AND c.search_vector @@ to_tsquery('simple', #{tsQuery})
              <if test="docId != null">AND c.doc_id = #{docId}</if>
              <if test="kbId != null">AND d.kb_id = #{kbId}</if>
              <if test="allowedKbIds != null">
                <choose>
                  <when test="allowedKbIds.size() > 0">
                    AND d.kb_id IN
                    <foreach collection="allowedKbIds" item="allowedKbId" open="(" separator="," close=")">#{allowedKbId}</foreach>
                  </when>
                  <otherwise>AND 1 = 0</otherwise>
                </choose>
              </if>
            ORDER BY score DESC, c.id ASC
            LIMIT #{limit}
            </script>
            """)
    List<KnowledgeChunkHit> lexicalTsRankSearch(@Param("tsQuery") String tsQuery,
                                                 @Param("docId") Long docId,
                                                 @Param("kbId") Long kbId,
                                                 @Param("allowedKbIds") List<Long> allowedKbIds,
                                                 @Param("limit") int limit);

    /**
     * BM25 词项通道（ParadeDB pg_search + pdb.jieba）：索引字段为 content 与 section_path；不按 embedding_model 过滤。
     */
    @InterceptorIgnore(tenantLine = "true")
    @Select("""
            <script>
            SELECT c.id AS chunk_id, c.doc_id, c.chunk_index, c.title, c.section_path, c.content,
                   pdb.score(c.id) AS score
            FROM yy_ai_knowledge_chunk c
            JOIN yy_ai_knowledge_doc d ON d.id = c.doc_id
            WHERE d.delete_time = 0
              AND d.status = 'READY'
              AND (c.content ||| CAST(#{query} AS text) OR c.section_path ||| CAST(#{query} AS text))
              <if test="docId != null">AND c.doc_id = #{docId}</if>
              <if test="kbId != null">AND d.kb_id = #{kbId}</if>
              <if test="allowedKbIds != null">
                <choose>
                  <when test="allowedKbIds.size() > 0">
                    AND d.kb_id IN
                    <foreach collection="allowedKbIds" item="allowedKbId" open="(" separator="," close=")">#{allowedKbId}</foreach>
                  </when>
                  <otherwise>AND 1 = 0</otherwise>
                </choose>
              </if>
            ORDER BY score DESC, c.id ASC
            LIMIT #{limit}
            </script>
            """)
    List<KnowledgeChunkHit> lexicalBm25Search(@Param("query") String query,
                                              @Param("docId") Long docId,
                                              @Param("kbId") Long kbId,
                                              @Param("allowedKbIds") List<Long> allowedKbIds,
                                              @Param("limit") int limit);

    /**
     * 用 ParadeDB pdb.jieba 对查询文本分词，按换行返回，供两种词项策略共用。
     */
    @Select("SELECT array_to_string(CAST(#{text} AS pdb.jieba)::text[], chr(10))")
    String tokenizeJieba(@Param("text") String text);

    @Select("""
            <script>
            SELECT c.id AS chunk_id, c.doc_id, c.chunk_index, c.title, c.section_path, c.content,
                   (c.embedding &lt;=&gt; CAST(#{queryVector} AS vector)) AS score
            FROM yy_ai_knowledge_chunk c
            JOIN yy_ai_knowledge_doc d ON d.id = c.doc_id
            WHERE d.delete_time = 0
              AND d.status = 'READY'
              AND d.embedding_model = #{embeddingModel}
              AND (c.embedding &lt;=&gt; CAST(#{queryVector} AS vector)) &lt;= #{maxDistance}
              <if test="docId != null">AND c.doc_id = #{docId}</if>
              <if test="kbId != null">AND d.kb_id = #{kbId}</if>
              <if test="allowedKbIds != null">
                <choose>
                  <when test="allowedKbIds.size() > 0">
                    AND d.kb_id IN
                    <foreach collection="allowedKbIds" item="allowedKbId" open="(" separator="," close=")">#{allowedKbId}</foreach>
                  </when>
                  <otherwise>AND 1 = 0</otherwise>
                </choose>
              </if>
            ORDER BY score ASC, c.id ASC
            LIMIT #{limit}
            </script>
            """)
    List<KnowledgeChunkHit> vectorSearch(@Param("queryVector") String queryVector,
                                         @Param("embeddingModel") String embeddingModel,
                                         @Param("maxDistance") double maxDistance,
                                         @Param("docId") Long docId,
                                         @Param("kbId") Long kbId,
                                         @Param("allowedKbIds") List<Long> allowedKbIds,
                                         @Param("limit") int limit);
}