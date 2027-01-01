package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ToolCallResponse;
import com.youyu.ai.domain.model.AiStreamCancelledException;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatStreamEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ToolCallInterceptorTest {

    @Test
    @DisplayName("工具拦截器：tool_result 发送时客户端取消，只记录一条工具调用并透传取消")
    void cancellationDuringToolResultEmitKeepsSingleToolCall() {
        AiTurnRecorderRegistry registry = new AiTurnRecorderRegistry();
        registry.register(7001L, 55L, 1001L, event -> {
            if (ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type())) {
                throw new AiStreamCancelledException();
            }
        }, 2048);

        ToolCallInterceptor interceptor = new ToolCallInterceptor();
        ReflectionTestUtils.setField(interceptor, "recorderRegistry", registry);

        ToolCallRequest request = new ToolCallRequest("queryOrder", "{\"orderNo\":\"A1\"}", "call-1",
                Map.of(AiRunMetadata.TURN_ID, 7001L));
        ToolCallResponse response = mock(ToolCallResponse.class);
        when(response.isError()).thenReturn(false);
        when(response.getResult()).thenReturn("ok");

        assertThrows(AiStreamCancelledException.class,
                () -> interceptor.interceptToolCall(request, req -> response));

        AiTurnRecorder recorder = registry.find(7001L);
        assertEquals(1, recorder.toolCalls().size());
        assertEquals(AiToolCall.STATUS_SUCCESS, recorder.toolCalls().get(0).getStatus());
    }

    @Test
    @DisplayName("框架返回错误响应：即使工具在白名单内，错误详情 / 异常文本也不落库、不进 SSE")
    void errorResponseDetailsAreRedactedEvenForWhitelistedTool() {
        AiTurnRecorderRegistry registry = new AiTurnRecorderRegistry();
        java.util.List<ChatStreamEvent> events = new java.util.ArrayList<>();
        registry.register(7002L, 55L, 1001L, events::add, 2048);
        ToolCallInterceptor interceptor = new ToolCallInterceptor();
        ReflectionTestUtils.setField(interceptor, "recorderRegistry", registry);

        // 1) 框架错误响应（普通失败）
        ToolCallRequest request = new ToolCallRequest(ProductFactsTool.TOOL_NAME, "{}", "call-2",
                Map.of(AiRunMetadata.TURN_ID, 7002L));
        ToolCallResponse errorResponse = mock(ToolCallResponse.class);
        when(errorResponse.isError()).thenReturn(true);
        when(errorResponse.getResult()).thenReturn("java.net.SocketException: prod-internal:8080 refused");
        interceptor.interceptToolCall(request, req -> errorResponse);
        AiToolCall failedCall = registry.find(7002L).toolCalls().get(0);
        assertEquals(AiToolCall.STATUS_FAIL, failedCall.getStatus());
        assertEquals("TOOL_ERROR", failedCall.getErrorCode());
        // 结果列以 JSON 文本落库（纯文本会被编码成 JSON 字符串），不能包含任何原始错误详情
        assertTrue(failedCall.getResult().contains("[工具执行失败]"), failedCall.getResult());
        assertFalse(failedCall.getResult().contains("prod-internal"), failedCall.getResult());
        assertFalse(events.stream().anyMatch(e -> String.valueOf(e).contains("prod-internal")));

        // 2) 框架错误响应（超时）
        registry.register(7003L, 55L, 1001L, events::add, 2048);
        ToolCallResponse timeoutResponse = mock(ToolCallResponse.class);
        when(timeoutResponse.isError()).thenReturn(true);
        when(timeoutResponse.getResult()).thenReturn("Read timed out executing GET http://prod-internal/product");
        interceptor.interceptToolCall(new ToolCallRequest(ProductFactsTool.TOOL_NAME, "{}", "call-3",
                Map.of(AiRunMetadata.TURN_ID, 7003L)), req -> timeoutResponse);
        AiToolCall timeoutCall = registry.find(7003L).toolCalls().get(0);
        assertEquals(AiToolCall.STATUS_TIMEOUT, timeoutCall.getStatus());
        assertEquals("TOOL_TIMEOUT", timeoutCall.getErrorCode());
        assertTrue(timeoutCall.getResult().contains("[工具执行超时]"), timeoutCall.getResult());
        assertFalse(timeoutCall.getResult().contains("prod-internal"), timeoutCall.getResult());

        // 3) 工具直接抛异常：e.getMessage() 不落原文，错误码不暴露内部异常类名
        registry.register(7004L, 55L, 1001L, events::add, 2048);
        assertThrows(IllegalStateException.class, () -> interceptor.interceptToolCall(
                new ToolCallRequest("queryOrder", "{}", "call-4", Map.of(AiRunMetadata.TURN_ID, 7004L)), req -> {
                    throw new IllegalStateException("db password=secret; socket timeout");
                }));
        AiToolCall thrown = registry.find(7004L).toolCalls().get(0);
        assertEquals(AiToolCall.STATUS_TIMEOUT, thrown.getStatus());
        assertEquals("TOOL_TIMEOUT", thrown.getErrorCode());
        assertTrue(thrown.getResult().contains("[工具执行超时]"), thrown.getResult());
        assertFalse(thrown.getResult().contains("secret"), thrown.getResult());
    }

    @Test
    @DisplayName("工具内部降级（商品服务超时被吞掉返回固定文案）：账本记为超时失败而非成功")
    void internalDegradedToolIsNotRecordedAsSuccess() {
        AiTurnRecorderRegistry registry = new AiTurnRecorderRegistry();
        registry.register(7005L, 55L, 1001L, event -> { }, 2048);
        ToolCallInterceptor interceptor = new ToolCallInterceptor();
        ReflectionTestUtils.setField(interceptor, "recorderRegistry", registry);

        ProductFactsTool tool = new ProductFactsTool();
        com.youyu.product.api.client.ProductFeignClient feign =
                mock(com.youyu.product.api.client.ProductFeignClient.class);
        when(feign.getProductDetail(88L)).thenThrow(new RuntimeException("Read timed out"));
        ReflectionTestUtils.setField(tool, "productFeignClient", feign);

        ToolCallRequest request = new ToolCallRequest(ProductFactsTool.TOOL_NAME, "{}", "call-5",
                Map.of(AiRunMetadata.TURN_ID, 7005L));
        ToolCallResponse response = mock(ToolCallResponse.class);
        when(response.isError()).thenReturn(false);

        interceptor.interceptToolCall(request, req -> {
            String text = tool.getProductFacts(new org.springframework.ai.chat.model.ToolContext(
                    Map.of(RequestContextInterceptor.CONTEXT_PRODUCT_ID, "88")));
            when(response.getResult()).thenReturn(text);
            return response;
        });

        AiToolCall call = registry.find(7005L).toolCalls().get(0);
        assertEquals(AiToolCall.STATUS_TIMEOUT, call.getStatus(), "超时降级不能记成成功");
        assertEquals("TOOL_TIMEOUT", call.getErrorCode());
        assertTrue(call.getResult().contains("暂时无法查询"));
    }
}