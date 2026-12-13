package com.youyu.ai.interfaces.task;

import com.youyu.ai.domain.repository.AiCallRecordRepository;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 流式孤儿记录收尾（触发适配器）。
 * <p>
 * SSE 开流前插 RUNNING，正常结束结算 SUCCESS / PARTIAL；进程被 kill 时没人写终态，
 * 记录会永远卡在 RUNNING。本任务把超过阈值的 RUNNING 收成 FAIL(STREAM_ABANDONED)，
 * 保证账本不留悬挂状态，也不污染「半截回答算多少」的口径。
 * <p>
 * 与其他 scheduled task 一致：生产把 {@code @EnableScheduling} 停掉，换 xxl-job 触发本方法。
 */
@Slf4j
@Component
public class AiStreamReaperTask {

    @Resource
    private AiCallRecordRepository callRecordRepository;

    /**
     * 超过多久的 RUNNING 视为孤儿。
     * <p>
     * 默认 35 分钟 = SSE 超时（30 分钟）+ 5 分钟缓冲：阈值必须大于 SSE 超时，
     * 否则还在正常吐字的长回答会被提前判成孤儿。
     */
    @Value("${youyu.ai.stream.orphan-timeout-ms:2100000}")
    private long orphanTimeoutMs;

    /** 每 5 分钟扫一次 */
    @Scheduled(fixedDelayString = "${youyu.ai.stream.reap-interval-ms:300000}",
            initialDelayString = "${youyu.ai.stream.reap-initial-delay-ms:60000}")
    public void reapOrphans() {
        int reaped = callRecordRepository.failStaleRunning(orphanTimeoutMs);
        if (reaped > 0) {
            log.warn("已收尾 {} 条流式孤儿调用记录（RUNNING → FAIL）", reaped);
        }
    }
}
