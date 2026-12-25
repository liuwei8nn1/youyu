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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
}