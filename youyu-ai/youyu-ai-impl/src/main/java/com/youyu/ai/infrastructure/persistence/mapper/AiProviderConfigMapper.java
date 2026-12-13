package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiProviderConfigDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 提供商配置 Mapper。
 */
@Mapper
public interface AiProviderConfigMapper extends BaseDao<AiProviderConfigDO> {
}
