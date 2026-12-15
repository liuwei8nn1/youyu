package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.exception.MqSendException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import com.youyu.framework.mq.enhancer.MessageConverter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.doThrow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DefaultYouYuMqTemplate 严格模式（sendStrict）单元测试
 * <p>
 * 测试重点：调用边界校验（必须在业务事务内、补偿服务必须装配），
 * 以及"预写落表 + afterCommit 钩子注册"的衔接——发送本身委托给补偿服务，此处不重复测。
 * 全部使用 Mock 依赖，不连真实 MQ / 数据库 / 事务管理器。
 */
class DefaultYouYuMqTemplateStrictTest {

    private static final String PAYLOAD_JSON = "{\"orderId\":1}";

    @AfterEach
    void tearDown() {
        // 清理 ThreadLocal 事务状态，避免污染同线程的后续用例
        TransactionSynchronizationManager.clear();
    }

    private DefaultYouYuMqTemplate newTemplate(MessageCompensationService compensationService) {
        @SuppressWarnings("unchecked")
        ObjectProvider<MessageCompensationService> serviceProvider = mock(ObjectProvider.class);
        when(serviceProvider.getIfAvailable()).thenReturn(compensationService);
        @SuppressWarnings("unchecked")
        ObjectProvider<com.youyu.framework.mq.enhancer.DelayMessageDispatcher> delayProvider = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository> repoProvider =
                mock(ObjectProvider.class);

        MessageConverter converter = mock(MessageConverter.class);
        when(converter.toJson(any())).thenReturn(PAYLOAD_JSON);

        return new DefaultYouYuMqTemplate(mock(com.youyu.framework.mq.adapter.MqProducerAdapter.class),
                converter, delayProvider, repoProvider, serviceProvider, "youyu-order", 3, null);
    }

    @Test
    @SuppressWarnings("unchecked")
    void metricsFailureCannotCauseCompensationOrMaskAsyncFailure() {
        MqProducerAdapter adapter = mock(MqProducerAdapter.class);
        MessageConverter converter = mock(MessageConverter.class);
        when(converter.toJson(any())).thenReturn(PAYLOAD_JSON);
        MeterRegistry registry = new SimpleMeterRegistry();
        registry.config().onMeterAdded(meter -> { throw new IllegalStateException("metrics"); });
        ObjectProvider<MessageCompensationRepository> repository = mock(ObjectProvider.class);
        var template = new DefaultYouYuMqTemplate(adapter, converter, mock(ObjectProvider.class),
                repository, mock(ObjectProvider.class), "orders", 3, registry);
        var request = SendRequest.of("orders", "created", "body");
        template.send(request);
        org.mockito.Mockito.verifyNoInteractions(repository);
        var original = new IllegalStateException("broker");
        doThrow(original).when(adapter).doSend(any(), any(), any());
        var failure = assertThrows(CompletionException.class, () -> template.sendAsync(request).join());
        assertTrue(failure.getCause() instanceof MqSendException);
        assertSame(original, failure.getCause().getCause());
    }

    /** 开启 Spring 事务同步（模拟 @Transactional 内：synchronization + actualTransactionActive 同时生效） */
    private void beginTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    /** 场景：无事务调用 = API 误用，必须快速失败（预写记录要与业务变更同事务） */
    @Test
    void sendStrict_noTransaction_shouldFailFast() {
        DefaultYouYuMqTemplate template = newTemplate(mock(MessageCompensationService.class));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> template.sendStrict(SendRequest.of("order-topic", "created", "ORDER_CREATED_1", new Object())));

        assertTrue(ex.getMessage().contains("事务"));
    }

    /** 场景：补偿机制未装配（无 DataSource / 补偿关闭），sendStrict 无法工作，必须快速失败 */
    @Test
    void sendStrict_compensationServiceMissing_shouldFailFast() {
        beginTransaction();
        DefaultYouYuMqTemplate template = newTemplate(null);

        assertThrows(IllegalStateException.class,
                () -> template.sendStrict(SendRequest.of("order-topic", "created", "ORDER_CREATED_1", new Object())));
    }

    /**
     * 场景：事务内调用 → 委托补偿服务落预写记录（payload 已转 JSON），
     * 并注册 afterCommit 钩子；手动触发提交回调后，钩子把记录交回补偿服务发送
     */
    @Test
    void sendStrict_inTransaction_shouldPrepareRecordAndRegisterAfterCommitHook() {
        beginTransaction();
        MessageCompensationService compensationService = mock(MessageCompensationService.class);
        MessageCompensationRecord prepared = MessageCompensationRecord.createStrict(
                "msg-strict-001", "order-topic", "created", "ORDER_CREATED_1",
                PAYLOAD_JSON, 3, 0L, 5);
        prepared.setId(1L);
        when(compensationService.prepareStrict(anyString(), eq("order-topic"), eq("created"),
                eq("ORDER_CREATED_1"), eq(PAYLOAD_JSON), eq(0L))).thenReturn(prepared);

        DefaultYouYuMqTemplate template = newTemplate(compensationService);
        template.sendStrict(SendRequest.of("order-topic", "created", "ORDER_CREATED_1", new Object()));

        // 钩子已注册（此刻还未发送）
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());
        verify(compensationService, never()).deliverStrict(any());

        // 手动触发事务提交回调：钩子把记录交回补偿服务发送
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        verify(compensationService).deliverStrict(prepared);
    }
}
