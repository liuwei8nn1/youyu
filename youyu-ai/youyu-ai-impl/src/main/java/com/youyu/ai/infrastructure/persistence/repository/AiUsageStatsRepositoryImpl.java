package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.repository.AiUsageStatsRepository;
import com.youyu.ai.infrastructure.persistence.entity.AiUsageStatsDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiUsageStatsMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * AI 用量统计仓储实现：删除 + 重算必须在同一事务里，避免查询侧看到空窗。
 */
@Repository
public class AiUsageStatsRepositoryImpl
        extends BaseRepositoryImpl<AiUsageStatsDO, AiUsageStatsMapper, Long>
        implements AiUsageStatsRepository {

    @Override
    @Transactional
    public void rebuildDaily(LocalDate date) {
        baseDao.delete(new SmartQueryWrapper<AiUsageStatsDO>()
                .eq(AiUsageStatsDO.STAT_DATE, date));
        baseDao.rebuildByDate(date, date.plusDays(1));
    }
}