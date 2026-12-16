package com.youyu.ai.application.service;

import com.youyu.ai.domain.repository.AiCallRecordRepository;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AI 流式孤儿记录收尾应用服务：接口层定时任务只做触发，数据操作收敛到应用层。
 */
@Slf4j
@Service
public class AiStreamReaperApplicationService {

    @Resource
    private AiCallRecordRepository callRecordRepository;

    /**
     * 把超过阈值的 RUNNING 调用记录收成 FAIL(STREAM_ABANDONED)。
     *
     * @return 实际收尾条数
     */
    public int reapStaleRunning(long orphanTimeoutMs) {
        int reaped = callRecordRepository.failStaleRunning(orphanTimeoutMs);
        if (reaped > 0) {
            log.warn("已收尾 {} 条流式孤儿调用记录（RUNNING → FAIL）", reaped);
        }
        return reaped;
    }
}