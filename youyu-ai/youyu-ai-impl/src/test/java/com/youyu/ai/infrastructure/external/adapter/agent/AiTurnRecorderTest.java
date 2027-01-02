package com.youyu.ai.infrastructure.external.adapter.agent;

import com.youyu.ai.domain.model.AiStreamCancelledException;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ModelCallUsage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 单轮采集器与思考内容提取：只测内存行为，不连数据库、不联网。
 */
class AiTurnRecorderTest {

    @Test
    @DisplayName("模型调用：同一调用内 usage 取最大值，多次调用分别成快照并可汇总 token")
    void modelCallsCapturePerCallUsage() {
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, null, 2048);

        AiTurnRecorder.ModelCallState first = recorder.beginModelCall("mock", "model-a", 150, 600);
        recorder.acceptUsage(first, 10, 2);
        recorder.acceptUsage(first, 8, 5);
        recorder.finishModelCall(first, true, null);

        AiTurnRecorder.ModelCallState second = recorder.beginModelCall("mock", "model-a", 150, 600);
        recorder.acceptUsage(second, 20, 7);
        recorder.finishModelCall(second, true, null);

        List<ModelCallUsage> calls = recorder.modelCalls();
        assertEquals(2, calls.size());
        assertEquals(10, calls.get(0).promptTokens());
        assertEquals(5, calls.get(0).completionTokens());
        assertTrue(calls.get(0).success());
        assertEquals(20, calls.get(1).promptTokens());
        assertEquals(7, calls.get(1).completionTokens());
        assertEquals(30, recorder.promptTokens());
        assertEquals(12, recorder.completionTokens());
    }

    @Test
    @DisplayName("思考内容：增量拼接并实时发出 reasoning_delta，仅思考也算已有输出")
    void reasoningDeltaIsCollectedAndEmitted() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, events::add, 2048);
        AiTurnRecorder.ModelCallState state = recorder.beginModelCall("mock", "model-r", 0, 0);

        recorder.appendReasoning(state, "先看");
        recorder.appendReasoning(state, "订单");

        assertEquals("先看订单", recorder.reasoning());
        assertTrue(recorder.hasReasoning());
        assertTrue(recorder.hasOutput(""));
        assertEquals(2, events.size());
        assertEquals(ChatStreamEvent.TYPE_REASONING_DELTA, events.get(0).type());
        assertEquals("先看", events.get(0).text());
        assertEquals("订单", events.get(1).text());
    }

    @Test
    @DisplayName("思考内容：provider 按累计口径返回时只追加新增部分，不重复推送")
    void cumulativeReasoningIsDeduplicated() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, events::add, 2048);
        AiTurnRecorder.ModelCallState state = recorder.beginModelCall("dashscope", "deepseek", 0, 0);

        recorder.appendReasoning(state, "先", "CUMULATIVE");
        recorder.appendReasoning(state, "先看", "CUMULATIVE");
        recorder.appendReasoning(state, "先看订单", "CUMULATIVE");
        recorder.appendReasoning(state, "先看订单", "CUMULATIVE");

        assertEquals("先看订单", recorder.reasoning());
        assertEquals(3, events.size());
        assertEquals("先", events.get(0).text());
        assertEquals("看", events.get(1).text());
        assertEquals("订单", events.get(2).text());
    }

    @Test
    @DisplayName("思考内容：DELTA 口径下重复片段与前缀片段都按新增追加")
    void deltaReasoningKeepsRepeatedAndPrefixChunks() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, events::add, 2048);
        AiTurnRecorder.ModelCallState state = recorder.beginModelCall("mock", "model-d", 0, 0);

        recorder.appendReasoning(state, "A", "DELTA");
        recorder.appendReasoning(state, "A", "DELTA");
        recorder.appendReasoning(state, "AB", "DELTA");

        assertEquals("AAAB", recorder.reasoning());
        assertEquals(3, events.size());
        assertEquals("A", events.get(0).text());
        assertEquals("A", events.get(1).text());
        assertEquals("AB", events.get(2).text());
    }

    @Test
    @DisplayName("摘要调用：独立记账，不计入正文模型调用汇总")
    void summaryCallIsRecordedSeparately() {
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, null, 2048);

        recorder.recordSummaryCall("mock", "base-model", 100, 20, 150, 600, 12L);
        recorder.recordSummaryCall("mock", "base-model", 0, 0, 150, 600, 12L);

        assertEquals(1, recorder.summaryCalls().size());
        assertEquals(100, recorder.summaryCalls().get(0).promptTokens());
        assertEquals(20, recorder.summaryCalls().get(0).completionTokens());
        assertEquals(100, recorder.summaryPromptTokens());
        assertEquals(20, recorder.summaryCompletionTokens());
        assertTrue(recorder.modelCalls().isEmpty());
        assertEquals(0, recorder.promptTokens());
    }

    @Test
    @DisplayName("工具调用：分配递增 callIndex、按顺序返回明细，SSE 结果超长截断并标记 truncated")
    void toolCallsCaptureAndTruncateResult() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, events::add, 5);

        AiTurnRecorder.ToolCallStart first = recorder.beginToolCall("call-1", "queryOrder",
                "{\"orderNo\":\"A1\"}");
        recorder.finishToolCall(first, "{\"status\":\"PAID\",\"amount\":\"100\"}", AiToolCall.STATUS_SUCCESS, null);
        AiTurnRecorder.ToolCallStart second = recorder.beginToolCall("call-2", "queryCoupon", null);
        recorder.finishToolCall(second, "err", AiToolCall.STATUS_TIMEOUT, "TOOL_TIMEOUT");

        List<AiToolCall> calls = recorder.toolCalls();
        assertEquals(2, calls.size());
        assertEquals(1, calls.get(0).getCallIndex());
        assertEquals("queryOrder", calls.get(0).getToolName());
        assertEquals(AiToolCall.STATUS_SUCCESS, calls.get(0).getStatus());
        assertEquals(AiToolCall.STATUS_TIMEOUT, calls.get(1).getStatus());
        assertEquals(7001L, calls.get(0).getTurnId());
        assertEquals(55L, calls.get(0).getConversationId());

        assertEquals(4, events.size());
        assertEquals(ChatStreamEvent.TYPE_TOOL_CALL, events.get(0).type());
        assertEquals("call-1", events.get(0).toolCallId());
        ChatStreamEvent resultEvent = events.get(1);
        assertEquals(ChatStreamEvent.TYPE_TOOL_RESULT, resultEvent.type());
        assertTrue(resultEvent.truncated());
        assertEquals(5, resultEvent.result().codePointCount(0, resultEvent.result().length()));
        assertFalse(events.get(3).truncated());
    }

    @Test
    @DisplayName("工具调用：tool_result 发送时取消，重复 finish 不重复入账")
    void finishToolCallIsIdempotentWhenCancelled() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, event -> {
            if (ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type())) {
                throw new AiStreamCancelledException();
            }
            events.add(event);
        }, 2048);

        AiTurnRecorder.ToolCallStart start = recorder.beginToolCall("call-1", "queryOrder", "{}");
        assertThrows(AiStreamCancelledException.class,
                () -> recorder.finishToolCall(start, "ok", AiToolCall.STATUS_SUCCESS, null));
        // 模拟拦截器 catch 分支再次收尾：幂等忽略
        recorder.finishToolCall(start, "err", AiToolCall.STATUS_FAIL, "TOOL_ERROR");

        List<AiToolCall> calls = recorder.toolCalls();
        assertEquals(1, calls.size());
        assertEquals(AiToolCall.STATUS_SUCCESS, calls.get(0).getStatus());
        assertEquals(1, events.size());
    }

    @Test
    @DisplayName("工具调用：tool_call 事件发送时客户端取消，不进入活动集合，收尾不会生成超时记录")
    void cancelDuringToolCallEventDoesNotLeaveActiveToolCall() {
        List<ChatStreamEvent> events = new ArrayList<>();
        AiTurnRecorder recorder = new AiTurnRecorder(7001L, 55L, 1001L, event -> {
            if (ChatStreamEvent.TYPE_TOOL_CALL.equals(event.type())) {
                throw new AiStreamCancelledException();
            }
            events.add(event);
        }, 2048);

        assertThrows(AiStreamCancelledException.class,
                () -> recorder.beginToolCall("call-1", "getProductFacts", "{}"));
        // 外层异常收尾：尚未进入工具执行，不应补记 TOOL_TIMEOUT，也不应补发 tool_result
        recorder.abortUnfinishedToolCalls();

        assertTrue(recorder.toolCalls().isEmpty(), "客户端取消发生在工具执行前，不应产生工具调用记录");
        assertTrue(events.isEmpty(), "取消后不应再发出其它事件: " + events);
    }

    @Test
    @DisplayName("思考内容提取：兼容字符串、列表、嵌套 Map 与优先级 key")
    void extractsReasoningFromProviderMetadata() {
        assertEquals("想一下", ReasoningContentExtractor.extract(response(Map.of("reasoning_content", "想一下"))));
        assertEquals("ab", ReasoningContentExtractor.extract(response(Map.of("thinkingContent", List.of("a", "b")))));
        assertEquals("嵌套", ReasoningContentExtractor.extract(
                response(Map.of("extra", "ignored", "reasoning", Map.of("reasoningContent", "嵌套")))));
        assertEquals("", ReasoningContentExtractor.extract(response(Map.of("finishReason", "stop"))));
        assertEquals("", ReasoningContentExtractor.extract(null));
    }

    private static ChatResponse response(Map<String, Object> metadata) {
        ChatResponse response = mock(ChatResponse.class);
        Generation generation = mock(Generation.class);
        AssistantMessage message = mock(AssistantMessage.class);
        when(response.getResult()).thenReturn(generation);
        when(generation.getOutput()).thenReturn(message);
        when(message.getMetadata()).thenReturn(metadata);
        return response;
    }
}