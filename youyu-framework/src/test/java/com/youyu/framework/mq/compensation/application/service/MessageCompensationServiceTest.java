package com.youyu.framework.mq.compensation.application.service;

import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MessageCompensationService 单元测试
 * <p>
 * 测试重点：重试状态机——重发失败但未达上限时必须留在待处理（0）并按指数退避排期，
 * 只有次数用尽才转终态（3）；单条脏数据不得阻断整批；逐条抢占失败（已被其他实例拿走）必须直接跳过。
 * <p>
 * 全部使用 Mock 依赖，不连真实 MQ / 数据库。
 */
class MessageCompensationServiceTest {

    private MessageCompensationRepository repository;
    private YouYuMqTemplate mqTemplate;
    private MqCompensationProperties properties;
    private MessageCompensationService service;

    @BeforeEach
    void setUp() {
        repository = mock(MessageCompensationRepository.class);
        mqTemplate = mock(YouYuMqTemplate.class);
        properties = new MqCompensationProperties();
        properties.setMaxRetryCount(3);
        properties.setRetryIntervalSeconds(60);
        properties.setBatchSize(100);
        properties.setProcessingTimeoutSeconds(300);

        service = new MessageCompensationService(repository, mqTemplate, properties);

        // 默认假定本实例抢到了逐条抢占（并发防重的关卡）
        when(repository.markAsProcessing(anyLong(), anyInt())).thenReturn(true);
    }

    // ==================== 辅助方法 ====================

    private MessageCompensationRecord newRecord(int retryCount, int maxRetryCount) {
        MessageCompensationRecord record = MessageCompensationRecord.create(
                "msg-001", "order-topic", "timeout", null,
                "{\"orderId\":1}", maxRetryCount, 0L);
        record.setId(1L);
        record.setRetryCount(retryCount);
        return record;
    }

    private MessageCompensationRecord newRecordWithDelayAndKey(int retryCount, int maxRetryCount,
                                                                String key, long delayMillis) {
        MessageCompensationRecord record = MessageCompensationRecord.create(
                "msg-001", "order-topic", "timeout", key,
                "{\"orderId\":1}", maxRetryCount, delayMillis);
        record.setId(1L);
        record.setRetryCount(retryCount);
        return record;
    }

    private void stubScan(List<MessageCompensationRecord> records) {
        when(repository.findPendingCompensations(org.mockito.ArgumentMatchers.isNull(),
                anyInt(), any(Duration.class))).thenReturn(records);
    }

    private void stubSendFailure(String reason) {
        doThrow(new RuntimeException(reason)).when(mqTemplate).sendWithoutCompensation(any(SendRequest.class));
    }

    // ==================== 空扫描 ====================

    /** 场景：没有待补偿记录 */
    @Test
    void execute_noRecords_shouldReturnEmptyResult() {
        stubScan(List.of());

        MessageCompensationService.CompensationResult result = service.execute();

        assertEquals(0, result.scanned());
        assertEquals(0, result.success());
        verify(mqTemplate, never()).sendWithoutCompensation(any(SendRequest.class));
    }

    /** 场景：扫描时必须把"处理中"超时时间传给仓储，否则崩溃回收逻辑形同虚设 */
    @Test
    void execute_shouldPassProcessingTimeoutToRepository() {
        stubScan(List.of());

        service.execute();

        verify(repository).findPendingCompensations(null, 100, Duration.ofSeconds(300));
    }

    /** 场景：装配了服务名时，扫描必须按服务隔离，避免共用一张表时捞到别的服务 */
    @Test
    void execute_withServiceName_shouldScanOnlyOwnRecords() {
        MessageCompensationService scoped = new MessageCompensationService(
                repository, mqTemplate, properties, "order-service");
        when(repository.findPendingCompensations("order-service", 100, Duration.ofSeconds(300)))
                .thenReturn(List.of());

        scoped.execute();

        verify(repository).findPendingCompensations("order-service", 100, Duration.ofSeconds(300));
    }

    // ==================== 重发成功 ====================

    /** 场景：重发成功 → 终态 2；且 SendRequest 里 topic/tag/key/delay 四个概念独立传递 */
    @Test
    void execute_sendSuccess_shouldMarkStatusSuccessAndKeepAllRouteConcepts() {
        MessageCompensationRecord record = newRecordWithDelayAndKey(0, 3, "order-123", 30_000L);
        stubScan(List.of(record));

        MessageCompensationService.CompensationResult result = service.execute();

        assertEquals(MessageCompensationRecord.STATUS_SUCCESS, record.getStatus());
        assertEquals(1, result.success());
        assertEquals(0, result.retryScheduled());

        // ✅ 验证 SendRequest 构造：topic/tag/key/delay 独立传递
        verify(mqTemplate).sendWithoutCompensation(org.mockito.ArgumentMatchers.argThat(req ->
                "order-topic".equals(req.topic())
                        && "timeout".equals(req.tag())
                        && "order-123".equals(req.key())
                        && req.delayMillis() == 30_000L
        ));
        verify(repository).markAsProcessing(1L, MessageCompensationRecord.STATUS_PENDING);
        verify(repository, times(1)).update(record);
    }

    /** 场景：抢不到这条记录（已被其他实例置为处理中）→ 必须直接跳过，不能重发也不能回写 */
    @Test
    void execute_claimLost_shouldNotSendOrUpdate() {
        MessageCompensationRecord record = newRecord(0, 3);
        stubScan(List.of(record));
        when(repository.markAsProcessing(eq(1L), anyInt())).thenReturn(false);

        MessageCompensationService.CompensationResult result = service.execute();

        verify(mqTemplate, never()).sendWithoutCompensation(any(SendRequest.class));
        verify(repository, never()).update(any());
        assertEquals(0, result.success());
        assertEquals(0, result.retryScheduled());
        assertEquals(0, result.abandoned());
        assertEquals(MessageCompensationRecord.STATUS_PENDING, record.getStatus(), "本地对象也不应被推进");
    }

    // ==================== 重发失败但可重试 ====================

    /** 场景：首次重发失败 → 必须回到待处理（0），而不是终态（3） */
    @Test
    void execute_sendFailedButCanRetry_shouldKeepPendingStatus() {
        MessageCompensationRecord record = newRecord(0, 3);
        stubScan(List.of(record));
        stubSendFailure("MQ Broker 不可用");

        MessageCompensationService.CompensationResult result = service.execute();

        assertEquals(MessageCompensationRecord.STATUS_PENDING, record.getStatus(),
                "重试失败必须保持待处理，否则下一轮扫描再也取不到");
        assertEquals(1, record.getRetryCount(), "重试次数应 +1");
        assertEquals("MQ Broker 不可用", record.getErrorMessage());
        assertEquals(1, result.retryScheduled());
        assertEquals(0, result.abandoned());
        assertFalse(record.needsManualIntervention());
    }

    /** 场景：重试间隔为指数退避 —— 第 3 次失败应延后 60 * 2^(3-1) = 240 秒 */
    @Test
    void execute_sendFailed_shouldScheduleBackoffExponentially() {
        MessageCompensationRecord record = newRecord(2, 3);
        stubScan(List.of(record));
        stubSendFailure("send timeout");

        LocalDateTime before = LocalDateTime.now();
        service.execute();

        long seconds = Duration.between(before, record.getNextRetryTime()).getSeconds();
        assertTrue(seconds >= 235 && seconds <= 245,
                "第三次重试的退避时间应约为 240 秒，实际: " + seconds);
    }

    // ==================== 重发失败且已达上限 ====================

    /** 场景：重试次数已用尽 → 终态 3（需人工介入） */
    @Test
    void execute_sendFailedAndExhausted_shouldMarkStatusFailed() {
        MessageCompensationRecord record = newRecord(3, 3);
        stubScan(List.of(record));
        stubSendFailure("MQ Broker 不可用");

        MessageCompensationService.CompensationResult result = service.execute();

        assertEquals(MessageCompensationRecord.STATUS_FAILED, record.getStatus());
        assertEquals(3, record.getRetryCount(), "已达上限时不应再累加次数");
        assertEquals(1, result.abandoned());
        assertTrue(record.needsManualIntervention());
    }

    // ==================== 脏数据不阻塞整批 ====================

    /** 场景：第一条状态回写抛异常，第二条仍应被正常补偿 */
    @Test
    void execute_updateThrowsOnOneRecord_shouldContinueBatch() {
        MessageCompensationRecord dirty = newRecord(0, 3);
        dirty.setId(1L);
        MessageCompensationRecord healthy = newRecord(0, 3);
        healthy.setId(2L);
        stubScan(List.of(dirty, healthy));
        // 第一条从抢占开始就写不进库（连失败状态回写也会抛），但不能阻断整批
        when(repository.markAsProcessing(eq(1L), anyInt())).thenThrow(new RuntimeException("db down"));
        doThrow(new RuntimeException("db down")).when(repository).update(dirty);

        MessageCompensationService.CompensationResult result = service.execute();

        assertEquals(2, result.scanned());
        assertEquals(1, result.success(), "第二条应补偿成功");
        verify(mqTemplate, times(1)).sendWithoutCompensation(any(SendRequest.class));
    }

    // ==================== 领域模型状态方法 ====================

    /** markAsRetrying 只记录失败原因，状态仍为待处理 */
    @Test
    void markAsRetrying_shouldKeepPendingStatus() {
        MessageCompensationRecord record = newRecord(0, 3);
        record.markAsProcessing();

        record.markAsRetrying("boom");

        assertEquals(MessageCompensationRecord.STATUS_PENDING, record.getStatus());
        assertEquals("boom", record.getErrorMessage());
    }

    // ==================== 延迟消息重发：delayMillis 为 null 时默认 0 ====================

    @Test
    void execute_delayMillisNull_shouldSendImmediately() {
        MessageCompensationRecord record = MessageCompensationRecord.create(
                "msg-delay-null", "order-topic", "timeout", null,
                "{\"orderId\":99}", 3, 0L);
        record.setId(1L);
        record.setDelayMillis(null); // 设为 null 测默认值分支
        stubScan(List.of(record));

        service.execute();

        verify(mqTemplate).sendWithoutCompensation(org.mockito.ArgumentMatchers.argThat(req ->
                req.delayMillis() == 0L
        ));
        assertEquals(MessageCompensationRecord.STATUS_SUCCESS, record.getStatus());
    }

    // ==================== 严格模式：预写落表 + 提交后发送 ====================

    /**
     * prepareStrict 必须落一条 record_type=1 的预写记录，
     * next_retry_time = now + graceSeconds（宽限期内补偿扫描器不会接管）
     */
    @Test
    void prepareStrict_shouldSaveStrictRecordWithGrace() {
        LocalDateTime before = LocalDateTime.now();

        MessageCompensationRecord record = service.prepareStrict(
                "msg-strict-001", "order-topic", "created", "ORDER_CREATED_1",
                "{\"orderId\":1}", 0L);

        verify(repository).save(any(MessageCompensationRecord.class));
        assertEquals(MessageCompensationRecord.TYPE_STRICT_PREWRITE, record.getRecordType());
        assertEquals(MessageCompensationRecord.STATUS_PENDING, record.getStatus());
        assertEquals("msg-strict-001", record.getMessageId());
        // 宽限期：next_retry_time 落在 [now, now + grace + 1s) 区间
        assertFalse(record.getNextRetryTime().isBefore(before));
        assertTrue(record.getNextRetryTime().isBefore(before.plusSeconds(properties.getStrictGraceSeconds() + 1L)));
    }

    /** 严格模式发送成功：CAS 抢占 → 重发 → 物理删除（不走 status=2 保留路径） */
    @Test
    void deliverStrict_success_shouldSendAndDelete() {
        MessageCompensationRecord record = newStrictRecord();
        when(repository.markAsProcessing(1L, MessageCompensationRecord.STATUS_PENDING)).thenReturn(true);

        service.deliverStrict(record);

        verify(mqTemplate).sendWithoutCompensation(any(SendRequest.class));
        verify(repository).deleteById(1L);
        verify(repository, never()).update(any());
    }

    /** 抢占失败（宽限期后扫描器已接管）：本线程必须跳过，不能双发 */
    @Test
    void deliverStrict_claimFailed_shouldSkipSend() {
        MessageCompensationRecord record = newStrictRecord();
        when(repository.markAsProcessing(1L, MessageCompensationRecord.STATUS_PENDING)).thenReturn(false);

        service.deliverStrict(record);

        verify(mqTemplate, never()).sendWithoutCompensation(any());
        verify(repository, never()).deleteById(anyLong());
    }

    /** 发送失败且未达上限：复用补偿状态机，回 PENDING 退避，不删除记录 */
    @Test
    void deliverStrict_sendFailure_canRetry_shouldRequeue() {
        MessageCompensationRecord record = newStrictRecord();
        doThrow(new RuntimeException("broker down")).when(mqTemplate).sendWithoutCompensation(any());

        service.deliverStrict(record);

        verify(repository, never()).deleteById(anyLong());
        verify(repository).update(any(MessageCompensationRecord.class));
        assertEquals(MessageCompensationRecord.STATUS_PENDING, record.getStatus());
        assertEquals(1, record.getRetryCount());
    }

    /** 发送失败且已达上限：转人工（status=3），记录保留 */
    @Test
    void deliverStrict_sendFailure_exhausted_shouldMarkFailed() {
        MessageCompensationRecord record = newStrictRecord();
        record.setRetryCount(record.getMaxRetryCount());
        doThrow(new RuntimeException("broker down")).when(mqTemplate).sendWithoutCompensation(any());

        service.deliverStrict(record);

        verify(repository).update(any(MessageCompensationRecord.class));
        verify(repository, never()).deleteById(anyLong());
        assertEquals(MessageCompensationRecord.STATUS_FAILED, record.getStatus());
    }

    /** 严格模式预写记录：record_type=1、id=1、无延时 */
    private MessageCompensationRecord newStrictRecord() {
        MessageCompensationRecord record = MessageCompensationRecord.createStrict(
                "msg-strict-001", "order-topic", "created", "ORDER_CREATED_1",
                "{\"orderId\":1}", 3, 0L, 5);
        record.setId(1L);
        record.setServiceName("youyu-order");
        return record;
    }
}
