package com.youyu.ai.interfaces.task;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.external.adapter.graph.GraphKeys;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 流式孤儿记录收尾（触发适配器）。
 * <p>
 * SSE 开流前插 RUNNING，正常结束结算 SUCCESS / PARTIAL；进程被 kill 时没人写终态，
 * 记录会永远卡在 RUNNING。本任务把超过阈值的 RUNNING 收成 FAIL(STREAM_ABANDONED)，
 * 并释放对应运行的图检查点（软释放）——账本已判死，执行现场没有恢复价值，不释放会一直堆在
 * {@code GRAPH_THREAD} / {@code GRAPH_CHECKPOINT} 里。
 * <p>
 * 与其他 scheduled task 一致：生产把 {@code @EnableScheduling} 停掉，换 xxl-job 触发本方法。
 */
@Slf4j
@Component
public class AiStreamReaperTask {

    @Resource
    private AiCallRecordRepository callRecordRepository;

    @Resource
    private ObjectProvider<BaseCheckpointSaver> checkpointSaver;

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
        // 先取再收：两次查询用同一阈值，收尾与取列表之间的状态变化只会导致释放多几个（幂等），不会漏
        List<String> requestIds = callRecordRepository.listStaleRunningRequestIds(orphanTimeoutMs);
        int reaped = callRecordRepository.failStaleRunning(orphanTimeoutMs);
        if (reaped > 0) {
            log.warn("已收尾 {} 条流式孤儿调用记录（RUNNING → FAIL）", reaped);
            releaseCheckpoints(requestIds);
        }
    }

    private void releaseCheckpoints(List<String> requestIds) {
        BaseCheckpointSaver saver = checkpointSaver.getIfAvailable();
        if (saver == null) {
            return;
        }
        for (String requestId : requestIds) {
            try {
                saver.release(RunnableConfig.builder().threadId(GraphKeys.threadId(requestId)).build());
            } catch (Exception e) {
                log.warn("释放孤儿运行的检查点失败: requestId={}", requestId, e);
            }
        }
    }
}