package com.youyu.ai.infrastructure.persistence.mapper;

import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.framework.datasource.mybatis.BaseDao;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 调用记录 Mapper。
 */
@Mapper
public interface AiCallRecordMapper extends BaseDao<AiCallRecordDO> {
}
