package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiCallRecordConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiCallRecordMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * AI 调用记录仓储实现（追加 + 结算 + 孤儿收尾，不提供业务删除入口）。
 */
@Repository
public class AiCallRecordRepositoryImpl
        extends BaseRepositoryImpl<AiCallRecordDO, AiCallRecordMapper, Long>
        implements AiCallRecordRepository {

    /** 毫秒 → 秒（MySQL INTERVAL 的最小可用单位是秒） */
    private static final long MS_PER_SECOND = 1000L;

    @Resource
    private AiCallRecordMapper aiCallRecordMapper;

    @Override
    public void save(AiCallRecord record) {
        super.save(AiCallRecordConverter.toDO(record));
    }

    @Override
    public void settle(String requestId, CallSettlement settlement) {
        aiCallRecordMapper.settle(requestId, AiCallRecord.STATUS_RUNNING, settlement.status(),
                settlement.promptTokens(), settlement.completionTokens(),
                settlement.promptTokens() + settlement.completionTokens(),
                settlement.costMicros(), settlement.processingTimeMs(),
                settlement.providerCode(), settlement.model(),
                settlement.errorCode(), settlement.responseContent());
    }

    @Override
    public int failStaleRunning(long olderThanMs) {
        return aiCallRecordMapper.failStaleRunning(AiCallRecord.STATUS_RUNNING, AiCallRecord.STATUS_FAIL,
                "STREAM_ABANDONED", olderThanMs / MS_PER_SECOND);
    }

    @Override
    public List<String> listStaleRunningRequestIds(long olderThanMs) {
        return aiCallRecordMapper.listStaleRunningRequestIds(AiCallRecord.STATUS_RUNNING,
                olderThanMs / MS_PER_SECOND);
    }

    @Override
    public int clearContent(List<String> requestIds) {
        if (requestIds == null || requestIds.isEmpty()) {
            return 0;
        }
        return aiCallRecordMapper.clearContent(requestIds);
    }
}
