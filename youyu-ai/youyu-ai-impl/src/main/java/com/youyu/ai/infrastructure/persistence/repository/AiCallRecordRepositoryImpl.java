package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiCallRecordConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiCallRecordMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import org.springframework.stereotype.Repository;

/**
 * AI 调用记录仓储实现（只追加，不提供修改入口）。
 */
@Repository
public class AiCallRecordRepositoryImpl
        extends BaseRepositoryImpl<AiCallRecordDO, AiCallRecordMapper, Long>
        implements AiCallRecordRepository {

    @Override
    public void save(AiCallRecord record) {
        super.save(AiCallRecordConverter.toDO(record));
    }
}
