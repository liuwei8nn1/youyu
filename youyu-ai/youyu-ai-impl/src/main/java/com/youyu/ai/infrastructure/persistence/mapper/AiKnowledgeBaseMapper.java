package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeBaseDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * AI 知识库 Mapper：通用 CRUD 由 BaseDao 提供，用户授权表操作走注解 SQL。
 */
@Mapper
public interface AiKnowledgeBaseMapper extends BaseDao<AiKnowledgeBaseDO> {

    @Select("SELECT user_id FROM yy_ai_knowledge_base_user WHERE kb_id = #{kbId} ORDER BY user_id")
    List<Long> selectGrantUserIds(@Param("kbId") Long kbId);

    @Select("""
            <script>
            SELECT kb_id, COUNT(*) AS doc_count
            FROM yy_ai_knowledge_doc
            WHERE delete_time = 0 AND kb_id IN
            <foreach collection="kbIds" item="kbId" open="(" separator="," close=")">
                #{kbId}
            </foreach>
            GROUP BY kb_id
            </script>
            """)
    List<Map<String, Object>> countDocsByKbIds(@Param("kbIds") Collection<Long> kbIds);

    @Select("""
            <script>
            SELECT kb_id, user_id
            FROM yy_ai_knowledge_base_user
            WHERE kb_id IN
            <foreach collection="kbIds" item="kbId" open="(" separator="," close=")">
                #{kbId}
            </foreach>
            ORDER BY kb_id, user_id
            </script>
            """)
    List<Map<String, Object>> selectGrantUserIdsByKbIds(@Param("kbIds") Collection<Long> kbIds);

    /** 锁定未删除的知识库行，供删除知识库与上传资料在同一事务边界内串行化 */
    @Select("""
            SELECT id, name, description, visibility, owner_id, create_time, update_time
            FROM yy_ai_knowledge_base
            WHERE id = #{id} AND delete_time = 0
            FOR UPDATE
            """)
    AiKnowledgeBaseDO selectForUpdate(@Param("id") Long id);

    @Delete("DELETE FROM yy_ai_knowledge_base_user WHERE kb_id = #{kbId}")
    int deleteGrants(@Param("kbId") Long kbId);

    @Insert("""
            <script>
            INSERT INTO yy_ai_knowledge_base_user (kb_id, user_id)
            VALUES
            <foreach collection="userIds" item="userId" separator=",">
                (#{kbId}, #{userId})
            </foreach>
            </script>
            """)
    int insertGrants(@Param("kbId") Long kbId, @Param("userIds") List<Long> userIds);

    @Select("""
            SELECT b.id
            FROM yy_ai_knowledge_base b
            WHERE b.delete_time = 0
              AND (
                    b.visibility = 'PUBLIC'
                    OR b.owner_id = #{userId}
                    OR EXISTS (
                        SELECT 1 FROM yy_ai_knowledge_base_user u
                        WHERE u.kb_id = b.id AND u.user_id = #{userId}
                    )
              )
            ORDER BY b.id
            """)
    List<Long> selectAccessibleKbIds(@Param("userId") Long userId);
}
