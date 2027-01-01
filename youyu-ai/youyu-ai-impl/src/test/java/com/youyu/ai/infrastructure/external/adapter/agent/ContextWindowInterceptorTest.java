package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 请求级窗口裁剪：工具循环下最后一条可能是 ToolResponseMessage，裁剪不能拆开
 * assistant(tool_calls) → tool 响应 的配对，也不能从工具响应开始新窗口。
 */
class ContextWindowInterceptorTest {

    @Test
    @DisplayName("window=1：当前提问 + 工具调用链整段保留，ASSISTANT(tool_calls) 不被裁掉")
    void keepsCurrentToolExchangeWithTinyWindow() {
        List<Message> messages = List.of(
                new UserMessage("上一轮问题"),
                assistant("上一轮回答"),
                new UserMessage("这个商品怎么样"),
                assistantToolCall("call-1", "getProductFacts"),
                toolResponse("call-1", "getProductFacts", "商品名称：丹东草莓"));

        List<Message> kept = applyWindow(messages, 1);

        assertEquals(4, kept.size(), "保留：首条提问 + 当前提问 + assistant tool_calls + tool 响应");
        assertEquals("上一轮问题", ((UserMessage) kept.get(0)).getText());
        assertEquals("这个商品怎么样", ((UserMessage) kept.get(1)).getText());
        assertTrue(kept.get(2) instanceof AssistantMessage assistant && !assistant.getToolCalls().isEmpty(),
                "tool 响应前必须紧跟发起调用的 assistant(tool_calls)");
        assertTrue(kept.get(3) instanceof ToolResponseMessage);
        assertToolCallPairsIntact(kept);
    }

    @Test
    @DisplayName("同一轮连续两次工具调用：window=3 时整段工具链保留且配对完整")
    void keepsMultipleToolCallsInCurrentTurn() {
        List<Message> messages = List.of(
                new UserMessage("上一轮问题"),
                assistant("上一轮回答"),
                new UserMessage("查一下这个商品"),
                assistantToolCall("call-1", "getProductFacts"),
                toolResponse("call-1", "getProductFacts", "结果1"),
                assistantToolCall("call-2", "getProductFacts"),
                toolResponse("call-2", "getProductFacts", "结果2"));

        List<Message> kept = applyWindow(messages, 3);

        assertEquals(messages.size(), kept.size(), "历史本来就装得下，不应触发裁剪");
        assertToolCallPairsIntact(kept);
    }

    @Test
    @DisplayName("历史裁剪从用户提问边界起头，不产生孤立工具响应")
    void trimmedHistoryStartsAtUserBoundary() {
        List<Message> messages = List.of(
                new UserMessage("问题1"),
                assistantToolCall("old-1", "getProductFacts"),
                toolResponse("old-1", "getProductFacts", "旧结果"),
                assistant("旧回答"),
                new UserMessage("问题2"),
                assistantToolCall("old-2", "getProductFacts"),
                toolResponse("old-2", "getProductFacts", "旧结果2"),
                assistant("旧回答2"),
                new UserMessage("当前问题"),
                assistantToolCall("cur-1", "getProductFacts"),
                toolResponse("cur-1", "getProductFacts", "当前结果"));

        for (int window = 1; window <= 5; window++) {
            List<Message> kept = applyWindow(messages, window);
            assertToolCallPairsIntact(kept);
            assertEquals("当前问题", ((UserMessage) findLastUser(kept)).getText(), "window=" + window);
            assertTrue(kept.get(kept.size() - 1) instanceof ToolResponseMessage, "当前轮工具链完整保留");
        }
    }

    @Test
    @DisplayName("没有用户消息的中间态：不做裁剪，原样放行避免破坏配对")
    void noUserMessagePassesThroughUnchanged() {
        List<Message> messages = List.of(
                assistantToolCall("call-1", "getProductFacts"),
                toolResponse("call-1", "getProductFacts", "结果"));

        List<Message> kept = applyWindow(messages, 1);

        assertEquals(messages, kept);
    }

    @Test
    @DisplayName("首轮对话带工具调用：history 为空，不裁剪")
    void firstTurnWithToolCallIsUnchanged() {
        List<Message> messages = List.of(
                new UserMessage("这个商品怎么样"),
                assistantToolCall("call-1", "getProductFacts"),
                toolResponse("call-1", "getProductFacts", "结果"));

        List<Message> kept = applyWindow(messages, 1);

        assertEquals(messages, kept);
    }

    @Test
    @DisplayName("保留历史 SystemMessage（如摘要折叠前残留），不因裁剪丢失")
    void keepsSystemMessages() {
        List<Message> messages = List.of(
                new org.springframework.ai.chat.messages.SystemMessage("摘要"),
                new UserMessage("问题1"),
                assistant("回答1"),
                new UserMessage("当前问题"));

        List<Message> kept = applyWindow(messages, 1);

        assertTrue(kept.get(0) instanceof org.springframework.ai.chat.messages.SystemMessage);
        assertEquals("问题1", ((UserMessage) kept.get(1)).getText());
        assertEquals("当前问题", ((UserMessage) kept.get(2)).getText());
    }

    private static List<Message> applyWindow(List<Message> messages, int windowSize) {
        ContextWindowInterceptor interceptor = new ContextWindowInterceptor(windowSize);
        ModelRequest request = ModelRequest.builder().messages(messages).build();
        AtomicReference<List<Message>> captured = new AtomicReference<>();
        interceptor.interceptModel(request, req -> {
            captured.set(req.getMessages());
            return null;
        });
        return captured.get();
    }

    private static AssistantMessage assistant(String text) {
        return AssistantMessage.builder().content(text).build();
    }

    private static AssistantMessage assistantToolCall(String id, String name) {
        return AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", name, "{}")))
                .build();
    }

    private static ToolResponseMessage toolResponse(String id, String name, String data) {
        return ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(id, name, data)))
                .build();
    }

    private static UserMessage findLastUser(List<Message> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i) instanceof UserMessage user) {
                return user;
            }
        }
        throw new AssertionError("没有用户消息");
    }

    /** 每个 ToolResponseMessage 之前必须有带 toolCalls 的 AssistantMessage 且 callId 能对上 */
    private static void assertToolCallPairsIntact(List<Message> messages) {
        List<String> pendingToolCallIds = new ArrayList<>();
        for (Message message : messages) {
            if (message instanceof AssistantMessage assistant && !assistant.getToolCalls().isEmpty()) {
                pendingToolCallIds.clear();
                assistant.getToolCalls().forEach(call -> pendingToolCallIds.add(call.id()));
            } else if (message instanceof ToolResponseMessage toolResponses) {
                assertTrue(!pendingToolCallIds.isEmpty(),
                        "出现孤立工具响应（前面没有 assistant tool_calls）: " + messages);
                toolResponses.getResponses().forEach(response ->
                        assertTrue(pendingToolCallIds.contains(response.id()), "工具响应 callId 配对不上: " + response.id()));
            }
        }
    }
}
