package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeBaseDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * AI 知识库 Mapper：通用 CRUD 由 BaseDao 提供，用户授权表操作走注解 SQL。
 */
@Mapper
public interface AiKnowledgeBaseMapper extends BaseDao<AiKnowledgeBaseDO> {

    @Select("SELECT user_id FROM yy_ai_knowledge_base_user WHERE kb_id = #{kbId} ORDER BY user_id")
    List<Long> selectGrantUserIds(@Param("kbId") Long kbId);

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
