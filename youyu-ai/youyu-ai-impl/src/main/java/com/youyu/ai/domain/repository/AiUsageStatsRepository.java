package com.youyu.ai.domain.repository;

import java.time.LocalDate;

/**
 * AI 用量统计仓储端口。
 * <p>
 * 统计表是派生数据：按天从调用记录整段重算，允许随时删除重建。
 */
public interface AiUsageStatsRepository {

    /**
     * 重算某一天的聚合数据（先删当天、再按 user × scene 汇总写入）。
     * <p>
     * 幂等：重复执行结果一致，因此不需要水位线，也不需要消息补偿。
     */
    void rebuildDaily(LocalDate date);
}
