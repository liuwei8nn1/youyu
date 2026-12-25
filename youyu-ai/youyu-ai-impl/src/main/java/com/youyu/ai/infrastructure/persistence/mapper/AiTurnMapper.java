package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiTurnDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 会话轮次 Mapper：通用能力由 {@link BaseDao} 提供，查询与更新统一走 MyBatis-Plus Wrapper。
 */
@Mapper
public interface AiTurnMapper extends BaseDao<AiTurnDO> {
}