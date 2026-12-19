package com.youyu.ai.interfaces.task;

import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.application.service.AiKnowledgeIngestService;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 知识库资料异步处理（触发适配器）：DB 轮询 + 虚拟线程 + 超时收尾。
 * <p>
 * 不引 MQ：DB 状态本身就是投递语义（PENDING 未认领下轮重试，PROCESSING 超时由收尾任务兜底）。
 * <ul>
 *   <li><b>认领数量 = 空闲并发槽位</b>：先看信号量可用 permits，再按 permits 认领并立即提交执行，
 *       避免「已置 PROCESSING 但还在排队」的行被 15 分钟超时误判；</li>
 *   <li>虚拟线程执行器只建一次，限流靠信号量；不能每轮新建线程池不限速提交；</li>
 *   <li>多实例安全由 {@code FOR UPDATE SKIP LOCKED} + 状态 CAS 保证，不依赖 Redis 锁。</li>
 * </ul>
 * 与其他 scheduled task 一致：生产可停掉 {@code @EnableScheduling} 换 xxl-job 触发本方法。
 */
@Slf4j
@Component
public class AiKnowledgeIngestTask {

    @Resource
    private AiKnowledgeIngestService ingestService;

    @Resource
    private KnowledgeProperties properties;

    private final Semaphore slots = new Semaphore(0, true);

    private final AtomicBoolean polling = new AtomicBoolean(false);

    private final ExecutorService virtualExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @jakarta.annotation.PostConstruct
    void initSlots() {
        int permits = Math.max(1, properties.getProcessConcurrency());
        slots.release(permits);
        log.info("知识库处理任务已初始化: concurrency={}, pollIntervalMs={}",
                permits, properties.getProcessPollIntervalMs());
    }

    @PreDestroy
    void shutdown() {
        virtualExecutor.shutdown();
    }

    @Scheduled(fixedDelayString = "${youyu.ai.knowledge.process-poll-interval-ms:5000}",
            initialDelayString = "${youyu.ai.knowledge.process-initial-delay-ms:15000}")
    public void poll() {
        if (!polling.compareAndSet(false, true)) {
            return;
        }
        try {
            // 超时收尾独立于工作槽位：不能被长任务占住轮询线程
            ingestService.reapTimeout();

            int permits = slots.availablePermits();
            if (permits <= 0) {
                return;
            }
            List<Long> docIds = ingestService.claimPending(permits);
            for (Long docId : docIds) {
                slots.acquire();
                virtualExecutor.submit(() -> {
                    try {
                        ingestService.process(docId);
                    } catch (Exception e) {
                        log.error("知识库资料处理任务未捕获异常: docId={}", docId, e);
                    } finally {
                        slots.release();
                    }
                });
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("知识库处理任务被中断");
        } catch (Exception e) {
            log.error("知识库处理任务轮询异常", e);
        } finally {
            polling.set(false);
        }
    }
}