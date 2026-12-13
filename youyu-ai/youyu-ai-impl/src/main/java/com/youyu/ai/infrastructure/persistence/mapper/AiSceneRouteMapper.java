package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiSceneRouteDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 场景路由 Mapper。
 */
@Mapper
public interface AiSceneRouteMapper extends BaseDao<AiSceneRouteDO> {
}
