package com.youyu.ai.application.service;

import com.youyu.ai.domain.repository.AiUsageStatsRepository;
import com.youyu.framework.cache.redis.RedisUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * AI 用量日聚合应用服务。
 * <p>
 * 统计表（{@code yy_ai_usage_stats}）是派生数据，不需要实时写：整段重算「今天 + 昨天」，
 * 重算幂等，晚到的调用记录下一次重算就会进汇总。
 * <p>
 * 谁触发由接口层决定 —— 当前是 {@code interfaces/task/AiUsageStatsTask} 的 {@code @Scheduled}，
 * 上生产换成 xxl-job handler 调本方法即可；触发属「协议」层，不写进 application。
 * <p>
 * 顺带重算昨天的原因：跨零点前后写入的记录，按 create_time 归属可能落在前一天。
 */
@Slf4j
@Service
public class AiUsageStatsApplicationService {

    private static final String LOCK_KEY = "ai:usage:stats:lock";

    @Resource
    private AiUsageStatsRepository repository;

    /**
     * 重算今天与昨天的日聚合。失败直接抛出，由调度器记日志/告警，不在应用层吞异常。
     * <p>
     * 多实例部署时用 Redis 锁（watchdog 续期）抢占本轮执行权，抢不到说明其他实例正在重算，直接跳过。
     */
    public void rebuildRecent() {
        Boolean ran = RedisUtil.attemptInWatchdogLock(LOCK_KEY, () -> {
            doRebuildRecent();
            return Boolean.TRUE;
        }, () -> Boolean.FALSE);
        if (!Boolean.TRUE.equals(ran)) {
            log.debug("其他实例正在重算 AI 用量日聚合，本轮跳过");
        }
    }

    private void doRebuildRecent() {
        LocalDate today = LocalDate.now();
        repository.rebuildDaily(today);
        repository.rebuildDaily(today.minusDays(1));
        log.info("AI 用量日聚合完成，重算日期: {}, {}", today, today.minusDays(1));
    }
}
