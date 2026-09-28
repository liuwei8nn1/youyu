package com.youyu.framework.mq.compensation.infrastructure.task;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MqCompensationTask 单元测试
 * <p>
 * 测试重点：多实例下的抢占语义 —— 抢不到锁必须直接跳过，且异常不能终止调度线程；
 * 租约配置决定走固定租约还是 watchdog 续期。
 */
class MqCompensationTaskTest {

	private static final String LOCK_KEY = "yy:mq:compensation:youyu-order:yy_mq_message_compensation";

	private MessageCompensationService compensationService;
	private MqCompensationProperties properties;
	private DistributedLock distributedLock;
	private ObjectProvider<DistributedLock> lockProvider;
	private MqCompensationTask task;

	@SuppressWarnings("unchecked")
	@BeforeEach
	void setUp() {
		compensationService = mock(MessageCompensationService.class);
		properties = new MqCompensationProperties();
		properties.getSchedule().setLockLeaseSeconds(300);
		distributedLock = mock(DistributedLock.class);
		lockProvider = mock(ObjectProvider.class);
		task = new MqCompensationTask(compensationService, properties, lockProvider, LOCK_KEY);
	}

	/** 场景：未引入 Redis（无 DistributedLock Bean）→ 单机模式直接执行 */
	@Test
	void executeCompensation_withoutLock_shouldRunDirectly() {
		when(lockProvider.getIfUnique()).thenReturn(null);

		task.executeCompensation();

		verify(compensationService).execute();
	}

	/** 场景：抢到锁 → 执行补偿并释放锁 */
	@Test
	void executeCompensation_whenLockAcquired_shouldRunAndUnlock() throws InterruptedException {
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(eq(LOCK_KEY), eq(0L), anyLong())).thenReturn(true);

		task.executeCompensation();

		verify(compensationService).execute();
		verify(distributedLock).unlock(LOCK_KEY);
	}

	/** 场景：不配租约（默认 lock-lease-seconds=0）→ 必须走无 leaseTime 的重载，交给 watchdog 自动续期 */
	@Test
	void executeCompensation_withoutLeaseConfigured_shouldUseWatchdogOverload() throws InterruptedException {
		properties.getSchedule().setLockLeaseSeconds(0);
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(LOCK_KEY, 0L)).thenReturn(true);

		task.executeCompensation();

		verify(compensationService).execute();
		verify(distributedLock).unlock(LOCK_KEY);
		verify(distributedLock, never()).tryLock(anyString(), anyLong(), anyLong());
	}

	/** 场景：别的实例正在执行 → 本次必须跳过，不能重复重发 */
	@Test
	void executeCompensation_whenLockNotAcquired_shouldSkip() throws InterruptedException {
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(false);

		task.executeCompensation();

		verify(compensationService, never()).execute();
		// 没抢到锁不能去解锁，否则会释放别人的锁
		verify(distributedLock, never()).unlock(anyString());
	}

	/** 场景：补偿过程抛异常 → 锁必须释放，且异常不能外抛（否则调度线程退出，任务永久停摆） */
	@Test
	void executeCompensation_whenServiceThrows_shouldUnlockAndSwallow() throws InterruptedException {
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
		doThrow(new RuntimeException("boom")).when(compensationService).execute();

		assertDoesNotThrow(() -> task.executeCompensation());

		verify(distributedLock).unlock(LOCK_KEY);
	}

	/** 场景：锁租约到期后已转给其他实例，主动解锁会报错 → 不能影响调度线程 */
	@Test
	void executeCompensation_whenUnlockFails_shouldSwallow() throws InterruptedException {
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(anyString(), anyLong(), anyLong())).thenReturn(true);
		doThrow(new IllegalStateException("not locked by current thread")).when(distributedLock).unlock(LOCK_KEY);

		assertDoesNotThrow(() -> task.executeCompensation());

		verify(compensationService).execute();
	}

	/** 场景：等锁时被中断 → 必须恢复中断标志，否则 JVM 无法正常关闭 */
	@Test
	void executeCompensation_whenInterrupted_shouldRestoreInterruptFlag() throws InterruptedException {
		when(lockProvider.getIfUnique()).thenReturn(distributedLock);
		when(distributedLock.tryLock(anyString(), anyLong(), anyLong()))
				.thenThrow(new InterruptedException("interrupted"));

		assertDoesNotThrow(() -> task.executeCompensation());

		assertTrue(Thread.currentThread().isInterrupted(), "中断标志必须被重新设置");
		// 清除标志，避免影响其他用例
		Thread.interrupted();
		verify(compensationService, never()).execute();
	}
}
