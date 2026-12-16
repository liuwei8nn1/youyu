package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiModelConfigDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 模型配置 Mapper。
 */
@Mapper
public interface AiModelConfigMapper extends BaseDao<AiModelConfigDO> {
}