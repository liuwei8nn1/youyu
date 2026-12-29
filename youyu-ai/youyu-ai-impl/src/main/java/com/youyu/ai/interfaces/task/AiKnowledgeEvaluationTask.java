package com.youyu.ai.interfaces.task;

import com.youyu.ai.application.config.EvaluationProperties;
import com.youyu.ai.application.service.KnowledgeEvaluationRunService;
import com.youyu.ai.domain.repository.KnowledgeEvaluationRunRepository;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 知识库评测异步执行（DB 轮询 + 虚拟线程），模式与资料 ingest 任务一致：
 * 认领数量 = 空闲槽位；多实例由 FOR UPDATE SKIP LOCKED + 状态 CAS 保证；默认并发 1，避免放大模型费用。
 */
@Slf4j
@Component
public class AiKnowledgeEvaluationTask {

    private static final long INITIAL_DELAY_MS = 5_000L;

    @Resource
    private KnowledgeEvaluationRunService runService;

    @Resource
    private KnowledgeEvaluationRunRepository runRepository;

    @Resource
    private EvaluationProperties properties;

    private final Semaphore slots = new Semaphore(0, true);

    private final AtomicBoolean polling = new AtomicBoolean(false);

    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @jakarta.annotation.PostConstruct
    void initSlots() {
        int permits = Math.max(1, properties.getConcurrency());
        slots.release(permits);
        log.info("知识库评测任务已初始化: concurrency={}, pollIntervalMs={}",
                permits, properties.getPollIntervalMs());
    }

    @PreDestroy
    void shutdown() {
        virtualExecutor.shutdown();
    }

    @Scheduled(fixedDelayString = "${youyu.ai.evaluation.poll-interval-ms:3000}",
            initialDelay = INITIAL_DELAY_MS)
    public void poll() {
        if (!polling.compareAndSet(false, true)) {
            return;
        }
        try {
            int permits = slots.availablePermits();
            if (permits <= 0) {
                return;
            }
            List<Long> runIds = runRepository.claimPending(permits, LocalDateTime.now());
            for (Long runId : runIds) {
                slots.acquire();
                virtualExecutor.submit(() -> {
                    try {
                        runService.execute(runId);
                    } catch (Exception e) {
                        log.error("知识库评测任务未捕获异常: runId={}", runId, e);
                    } finally {
                        slots.release();
                    }
                });
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("知识库评测任务被中断");
        } catch (Exception e) {
            log.error("知识库评测任务轮询异常", e);
        } finally {
            polling.set(false);
        }
    }
}