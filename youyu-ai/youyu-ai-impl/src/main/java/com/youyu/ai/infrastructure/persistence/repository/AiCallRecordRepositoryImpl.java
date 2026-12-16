package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiCallRecordConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiCallRecordMapper;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 调用记录仓储实现（追加 + 结算 + 孤儿收尾，不提供业务删除入口）。
 */
@Repository
public class AiCallRecordRepositoryImpl
        extends BaseRepositoryImpl<AiCallRecordDO, AiCallRecordMapper, Long>
        implements AiCallRecordRepository {

    /** 毫秒 → 秒（孤儿阈值按秒换算） */
    private static final long MS_PER_SECOND = 1000L;

    @Resource
    private AiCallRecordMapper aiCallRecordMapper;

    @Override
    public void save(AiCallRecord record) {
        super.save(AiCallRecordConverter.toDO(record));
    }

    /**
     * 流式结算：RUNNING → 终态，回填 token / 成本 / 耗时 / 实际提供商与模型 / 错误码 / 响应正文。
     * <p>
     * 降级成功时实际提供商与开流前记录的主提供商不同，这两列必须一起更新，
     * 否则成本（按实际单价算）与提供商（记的是主提供商）会互相矛盾。
     * <p>
     * 必须带 {@code status = RUNNING} 条件：结算之后若再进异常分支（如助手消息落库失败），
     * 第二次结算只会影响 0 行，不会把已写好的 SUCCESS 覆盖成 PARTIAL。
     */
    @Override
    public void settle(String requestId, CallSettlement settlement) {
        aiCallRecordMapper.update(null, new UpdateWrapper<AiCallRecordDO>()
                .set(AiCallRecordDO.STATUS, settlement.status())
                .set(AiCallRecordDO.PROMPT_TOKENS, settlement.promptTokens())
                .set(AiCallRecordDO.COMPLETION_TOKENS, settlement.completionTokens())
                .set(AiCallRecordDO.TOTAL_TOKENS,
                        settlement.promptTokens() + settlement.completionTokens())
                .set(AiCallRecordDO.COST_MICROS, settlement.costMicros())
                .set(AiCallRecordDO.PROCESSING_TIME_MS, settlement.processingTimeMs())
                .set(AiCallRecordDO.PROVIDER_CODE, settlement.providerCode())
                .set(AiCallRecordDO.MODEL, settlement.model())
                .set(AiCallRecordDO.ERROR_CODE, settlement.errorCode())
                .set(AiCallRecordDO.RESPONSE_CONTENT, settlement.responseContent())
                .eq(AiCallRecordDO.REQUEST_ID, requestId)
                .eq(AiCallRecordDO.STATUS, AiCallRecord.STATUS_RUNNING));
    }

    /**
     * 收尾孤儿：RUNNING 且创建时间早于 now - 阈值 → FAIL(STREAM_ABANDONED)。
     */
    @Override
    public int failStaleRunning(long olderThanMs) {
        return aiCallRecordMapper.update(null, new UpdateWrapper<AiCallRecordDO>()
                .set(AiCallRecordDO.STATUS, AiCallRecord.STATUS_FAIL)
                .set(AiCallRecordDO.ERROR_CODE, "STREAM_ABANDONED")
                .eq(AiCallRecordDO.STATUS, AiCallRecord.STATUS_RUNNING)
                .lt(BaseDO.CREATE_TIME, staleThreshold(olderThanMs)));
    }

    /**
     * 列出孤儿记录的 request_id（阈值口径与 {@link #failStaleRunning} 一致）。
     */
    @Override
    public List<String> listStaleRunningRequestIds(long olderThanMs) {
        return aiCallRecordMapper.selectList(new SmartQueryWrapper<AiCallRecordDO>()
                .select(AiCallRecordDO.REQUEST_ID)
                .eq(AiCallRecordDO.STATUS, AiCallRecord.STATUS_RUNNING)
                .lt(BaseDO.CREATE_TIME, staleThreshold(olderThanMs))
                .isNotNull(AiCallRecordDO.REQUEST_ID)
                .ne(AiCallRecordDO.REQUEST_ID, ""))
                .stream()
                .map(AiCallRecordDO::getRequestId)
                .toList();
    }

    /** 抹掉指定调用的对话正文（删会话时用），统计所需的元数据保留 */
    @Override
    public int clearContent(List<String> requestIds) {
        if (requestIds == null || requestIds.isEmpty()) {
            return 0;
        }
        return aiCallRecordMapper.update(null, new UpdateWrapper<AiCallRecordDO>()
                .set(AiCallRecordDO.REQUEST_CONTENT, null)
                .set(AiCallRecordDO.RESPONSE_CONTENT, null)
                .in(AiCallRecordDO.REQUEST_ID, requestIds));
    }

    private LocalDateTime staleThreshold(long olderThanMs) {
        return LocalDateTime.now().minusSeconds(olderThanMs / MS_PER_SECOND);
    }
}