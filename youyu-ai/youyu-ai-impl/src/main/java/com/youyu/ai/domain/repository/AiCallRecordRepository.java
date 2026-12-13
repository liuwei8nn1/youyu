package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiCallRecord;

/**
 * AI 调用账本仓储端口。
 */
public interface AiCallRecordRepository {

    /**
     * 追加一条调用记录。
     * <p>
     * 记账失败不允许影响用户请求：调用方负责吞掉异常并记日志。
     */
    void save(AiCallRecord record);
}
