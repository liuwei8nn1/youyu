package com.youyu.framework.context;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import com.youyu.common.context.UserInfo;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * {@link ContextTaskDecorator} 的测试：透传什么、恢复什么、明确不透传什么。
 */
class ContextTaskDecoratorTest {

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newSingleThreadExecutor();
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
        UserContextHolder.clear();
        MerchantContextHolder.clear();
        MDC.clear();
    }

    @Test
    @DisplayName("提交线程的用户、登录态商户号和 TraceId 透传到执行线程")
    void propagatesContext() throws Exception {
        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).merchantId(10L).build());
        MerchantContextHolder.setMerchantId(10L);
        MDC.put(TraceIdGenerator.TRACE_ID, "trace-1");

        AtomicReference<Long> userId = new AtomicReference<>();
        AtomicReference<Long> merchantId = new AtomicReference<>();
        AtomicReference<String> traceId = new AtomicReference<>();

        Runnable decorated = ContextTaskDecorator.INSTANCE.decorate(() -> {
            userId.set(UserContextHolder.getUserId());
            merchantId.set(MerchantContextHolder.getLoginMerchantId());
            traceId.set(MDC.get(TraceIdGenerator.TRACE_ID));
        });
        executor.submit(decorated).get();

        assertEquals(1001L, userId.get());
        assertEquals(10L, merchantId.get());
        assertEquals("trace-1", traceId.get());
    }

    @Test
    @DisplayName("任务结束后恢复执行线程原有上下文，不把请求上下文残留到池线程")
    void restoresWorkerContext() throws Exception {
        executor.submit(() -> {
            UserContextHolder.setUserInfo(UserInfo.builder().userId(2002L).merchantId(20L).build());
            MerchantContextHolder.setMerchantId(20L);
            MDC.put(TraceIdGenerator.TRACE_ID, "worker");
        }).get();

        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).merchantId(10L).build());
        MerchantContextHolder.setMerchantId(10L);
        MDC.put(TraceIdGenerator.TRACE_ID, "trace-1");

        AtomicReference<Long> insideUserId = new AtomicReference<>();
        Runnable decorated = ContextTaskDecorator.INSTANCE.decorate(
                () -> insideUserId.set(UserContextHolder.getUserId()));
        executor.submit(decorated).get();
        assertEquals(1001L, insideUserId.get());

        AtomicReference<Long> afterUserId = new AtomicReference<>();
        AtomicReference<Long> afterMerchantId = new AtomicReference<>();
        AtomicReference<String> afterTraceId = new AtomicReference<>();
        executor.submit(() -> {
            afterUserId.set(UserContextHolder.getUserId());
            afterMerchantId.set(MerchantContextHolder.getLoginMerchantId());
            afterTraceId.set(MDC.get(TraceIdGenerator.TRACE_ID));
        }).get();

        assertEquals(2002L, afterUserId.get());
        assertEquals(20L, afterMerchantId.get());
        assertEquals("worker", afterTraceId.get());
    }

    @Test
    @DisplayName("不透传 runWithoutTenantScope 的显式作用域，只透传登录态商户号")
    void doesNotPropagateDeclaredScope() throws Exception {
        UserContextHolder.setUserInfo(UserInfo.builder().userId(1001L).merchantId(10L).build());
        MerchantContextHolder.setMerchantId(10L);

        AtomicReference<Boolean> hasScope = new AtomicReference<>();
        AtomicReference<Long> merchantId = new AtomicReference<>();
        MerchantContextHolder.runWithoutTenantScope(() -> {
            Runnable decorated = ContextTaskDecorator.INSTANCE.decorate(() -> {
                hasScope.set(MerchantContextHolder.hasScope());
                merchantId.set(MerchantContextHolder.currentMerchantId());
            });
            try {
                executor.submit(decorated).get();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertFalse(hasScope.get());
        assertEquals(10L, merchantId.get());
    }
}
