package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiTurnDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * AI 会话轮次 Mapper：通用能力由 {@link BaseDao} 提供，查询与更新统一走 MyBatis-Plus Wrapper。
 */
@Mapper
public interface AiTurnMapper extends BaseDao<AiTurnDO> {

    /**
     * 统计满足重试条件的轮次数：归属当前会话/用户、状态为失败、不是 SAVE_FAILED、且是该会话最后一轮。
     */
    @Select("""
            SELECT COUNT(*) FROM yy_ai_turn
            WHERE id = #{turnId}
              AND conversation_id = #{conversationId}
              AND user_id = #{userId}
              AND status = #{status}
              AND COALESCE(error_code, '') <> #{excludedErrorCode}
              AND NOT EXISTS (
                  SELECT 1 FROM yy_ai_turn newer
                  WHERE newer.conversation_id = #{conversationId}
                    AND newer.id > #{turnId}
              )
            """)
    long countRetryableFailedTurn(@Param("turnId") Long turnId,
                                  @Param("conversationId") Long conversationId,
                                  @Param("userId") Long userId,
                                  @Param("status") int status,
                                  @Param("excludedErrorCode") String excludedErrorCode);
}