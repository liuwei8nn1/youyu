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
 * 知识库资料异步处理（触发适配器）：DB 轮询 + 虚拟线程。
 * <p>
 * 不引 MQ：DB 状态本身就是投递语义（PENDING 未认领下轮重试）。
 * <ul>
 *   <li><b>认领数量 = 空闲并发槽位</b>：先看信号量可用 permits，再按 permits 认领并立即提交执行，
 *       每一条 PROCESSING 都已在执行，不存在排队中的行；</li>
 *   <li>处理中进度每批落库，页面可看进度并手动停止；不做超时收尾（服务重启留下的 PROCESSING 极低概率，人工点停止即可）；</li>
 *   <li>虚拟线程执行器只建一次，限流靠信号量；不能每轮新建线程池不限速提交；</li>
 *   <li>多实例安全由 {@code FOR UPDATE SKIP LOCKED} + 状态 CAS 保证，不依赖 Redis 锁。</li>
 * </ul>
 * 与其他 scheduled task 一致：生产可停掉 {@code @EnableScheduling} 换 xxl-job 触发本方法。
 */
@Slf4j
@Component
public class AiKnowledgeIngestTask {

    /** 启动后首次轮询延迟（毫秒）：避开启动阶段，不需要按环境调整 */
    private static final long INITIAL_DELAY_MS = 15_000L;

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