package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 知识库应用服务单测：删除知识库必须在事务内先锁行并检查资料数，再清理授权和逻辑删除。
 */
class AiKnowledgeBaseApplicationServiceTest {

    private AiKnowledgeBaseRepository baseRepository;
    private OperLogPublisher operLogPublisher;
    private AiKnowledgeBaseApplicationService service;

    @BeforeEach
    void setUp() {
        baseRepository = mock(AiKnowledgeBaseRepository.class);
        operLogPublisher = mock(OperLogPublisher.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        service = new AiKnowledgeBaseApplicationService();
        ReflectionTestUtils.setField(service, "baseRepository", baseRepository);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(txManager));
        ReflectionTestUtils.setField(service, "operLogPublisher", operLogPublisher);
    }

    @Test
    @DisplayName("删除知识库：事务内先锁行，确认无资料后清理授权并逻辑删除")
    void deleteLocksBaseThenRemovesWhenEmpty() {
        AiKnowledgeBase base = AiKnowledgeBase.restore(1L, "默认库", null, "PUBLIC", 1L, null, null);
        when(baseRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(base));
        when(baseRepository.countDocs(1L)).thenReturn(0L);
        when(baseRepository.removeById(1L)).thenReturn(true);

        service.delete(1L);

        var order = inOrder(baseRepository);
        order.verify(baseRepository).findByIdForUpdate(1L);
        order.verify(baseRepository).countDocs(1L);
        order.verify(baseRepository).replaceGrants(1L, List.of());
        order.verify(baseRepository).removeById(1L);
    }

    @Test
    @DisplayName("删除知识库：锁内发现仍有资料时拒绝删除，不清理授权也不写删除日志")
    void deleteRejectsWhenDocsExist() {
        AiKnowledgeBase base = AiKnowledgeBase.restore(1L, "默认库", null, "PUBLIC", 1L, null, null);
        when(baseRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(base));
        when(baseRepository.countDocs(1L)).thenReturn(1L);

        assertThrows(BusinessFaultException.class, () -> service.delete(1L));

        verify(baseRepository, never()).replaceGrants(any(), any());
        verify(baseRepository, never()).removeById(any());
        verify(operLogPublisher, never()).publish(any());
    }
}