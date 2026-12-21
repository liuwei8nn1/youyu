package com.youyu.ai.interfaces.task;

import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.application.service.AiKnowledgeIngestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识库处理任务（触发适配器）：认领数量不超过空闲槽位、并发槽位满时不重复认领、任务异常也归还槽位。
 * <p>
 * 不启动 Spring / 不连数据库：只验证轮询与信号量配合，处理链路在 AiKnowledgeIngestServiceTest 覆盖。
 */
class AiKnowledgeIngestTaskTest {

    private AiKnowledgeIngestService ingestService;
    private KnowledgeProperties properties;
    private AiKnowledgeIngestTask task;

    @BeforeEach
    void setUp() {
        ingestService = mock(AiKnowledgeIngestService.class);
        properties = new KnowledgeProperties();
        properties.setProcessConcurrency(2);
        task = new AiKnowledgeIngestTask();
        ReflectionTestUtils.setField(task, "ingestService", ingestService);
        ReflectionTestUtils.setField(task, "properties", properties);
        task.initSlots();
    }

    @AfterEach
    void tearDown() {
        task.shutdown();
    }

    @Test
    @DisplayName("认领数量 = 空闲槽位数；槽位占满时不重复认领，任务结束后槽位归还")
    void claimsOnlyFreeSlotsAndReleasesThem() throws Exception {
        when(ingestService.claimPending(anyInt())).thenReturn(List.of(1L, 2L), List.of());
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(2);
        doAnswer(inv -> {
            started.countDown();
            release.await(5, TimeUnit.SECONDS);
            finished.countDown();
            return null;
        }).when(ingestService).process(anyLong());

        task.poll();
        assertTrue(started.await(5, TimeUnit.SECONDS), "两份资料应同时开始处理（并发槽位 2）");
        verify(ingestService, times(1)).claimPending(2);

        // 两个槽位都在执行中：这轮轮询不得再认领
        task.poll();
        verify(ingestService, times(1)).claimPending(2);

        release.countDown();
        assertTrue(finished.await(5, TimeUnit.SECONDS));
        awaitTrue(() -> slots().availablePermits() == 2, "处理完成后槽位应全部归还");

        task.poll();
        verify(ingestService, times(2)).claimPending(2);
        verify(ingestService, times(1)).process(1L);
        verify(ingestService, times(1)).process(2L);
    }

    @Test
    @DisplayName("没有 PENDING 资料时不提交任何任务，也不消耗槽位")
    void doesNothingWhenNothingPending() {
        when(ingestService.claimPending(2)).thenReturn(List.of());

        task.poll();

        verify(ingestService, times(1)).claimPending(2);
        verify(ingestService, never()).process(anyLong());
        assertTrue(slots().availablePermits() == 2);
    }

    @Test
    @DisplayName("处理抛异常时槽位仍归还，下一轮可继续认领")
    void releasesSlotWhenProcessingThrows() throws Exception {
        when(ingestService.claimPending(2)).thenReturn(List.of(9L), List.of());
        doAnswer(inv -> {
            throw new IllegalStateException("boom");
        }).when(ingestService).process(9L);

        task.poll();
        awaitTrue(() -> slots().availablePermits() == 2, "异常退出的任务也应归还槽位");

        task.poll();
        verify(ingestService, times(2)).claimPending(2);
    }

    private Semaphore slots() {
        return (Semaphore) ReflectionTestUtils.getField(task, "slots");
    }

    private static void awaitTrue(BooleanSupplier condition, String message) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(10);
        }
        assertTrue(condition.getAsBoolean(), message);
    }
}
