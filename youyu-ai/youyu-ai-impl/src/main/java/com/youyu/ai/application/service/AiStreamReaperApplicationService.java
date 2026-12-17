package com.youyu.ai.application.service;

import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.framework.cache.lock.DistributedLock;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * AI 流式孤儿记录收尾应用服务：接口层定时任务只做触发，数据操作收敛到应用层。
 */
@Slf4j
@Service
public class AiStreamReaperApplicationService {

    private static final String LOCK_KEY = "ai:stream:reaper:lock";

    @Resource
    private AiCallRecordRepository callRecordRepository;

    @Resource
    private ObjectProvider<DistributedLock> distributedLockProvider;

    /**
     * 把超过阈值的 RUNNING 调用记录收成 FAIL(STREAM_ABANDONED)。
     * <p>
     * 多实例部署时用分布式锁抢占本轮执行权，抢不到跳过；收尾本身条件更新幂等。
     *
     * @return 实际收尾条数
     */
    public int reapStaleRunning(long orphanTimeoutMs) {
        DistributedLock lock = distributedLockProvider == null ? null : distributedLockProvider.getIfUnique();
        if (lock == null) {
            return doReapStaleRunning(orphanTimeoutMs);
        }
        try {
            if (!lock.tryLock(LOCK_KEY, 0)) {
                log.debug("其他实例正在收尾 AI 流式孤儿记录，本轮跳过");
                return 0;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("等待 AI 流式孤儿收尾分布式锁被中断，本轮跳过");
            return 0;
        }
        try {
            return doReapStaleRunning(orphanTimeoutMs);
        } finally {
            lock.unlock(LOCK_KEY);
        }
    }

    private int doReapStaleRunning(long orphanTimeoutMs) {
        int reaped = callRecordRepository.failStaleRunning(orphanTimeoutMs);
        if (reaped > 0) {
            log.warn("已收尾 {} 条流式孤儿调用记录（RUNNING → FAIL）", reaped);
        }
        return reaped;
    }
}