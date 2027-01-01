package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 摘要压缩 Hook 回归：当前轮已有摘要时，不应对已有摘要重复压缩；有新增历史时仍正常摘要。
 */
class ConversationSummaryHookTest {

    @Test
    @DisplayName("待压缩区域只有已有摘要（当前轮工具链完整保留）：跳过摘要，不再调用摘要模型")
    void skipsSummaryWhenOnlyExistingSummaryWouldBeCompressedAgain() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.call(any(Prompt.class))).thenReturn(summaryResponse("new summary"));
        ConversationSummaryHook hook = hook(delegate);

        List<Message> messages = List.of(
                new UserMessage("第一轮问题"),
                new SystemMessage(ConversationSummaryHook.SUMMARY_PREFIX + "\nsummary number 1"),
                new UserMessage("第二轮问题"),
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", ProductFactsTool.TOOL_NAME, "{}"))).build(),
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-2", "function", ProductFactsTool.TOOL_NAME, "{}"))).build());

        hook.beforeModel(messages, config());

        verify(delegate, never()).call(any(Prompt.class));
    }

    @Test
    @DisplayName("待压缩区域包含新增历史对话：仍正常生成新摘要")
    void summarizesWhenRegionContainsNewHistory() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.call(any(Prompt.class))).thenReturn(summaryResponse("merged summary"));
        ConversationSummaryHook hook = hook(delegate);

        List<Message> messages = List.of(
                new UserMessage("第一轮问题"),
                new SystemMessage(ConversationSummaryHook.SUMMARY_PREFIX + "\nsummary number 1"),
                new UserMessage("第二轮问题"),
                new AssistantMessage("第二轮回答"),
                new UserMessage("第三轮问题"),
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", ProductFactsTool.TOOL_NAME, "{}"))).build());

        hook.beforeModel(messages, config());

        verify(delegate, times(1)).call(any(Prompt.class));
    }

    @Test
    @DisplayName("摘要输入过滤已完成轮次商品工具事实：旧商品结果不进入摘要提示词")
    void summarizationInputDoesNotContainCompletedTurnProductToolFacts() {
        ChatModel delegate = mock(ChatModel.class);
        when(delegate.call(any(Prompt.class))).thenReturn(summaryResponse("merged summary"));
        ConversationSummaryHook hook = new ConversationSummaryHook(
                new SummaryChatModel(delegate, "summary-model"), 1, 2, 1, "压缩摘要：\n%s");
        List<Message> messages = List.of(
                new UserMessage("第一轮商品问题"),
                AssistantMessage.builder().content("").toolCalls(List.of(
                        new AssistantMessage.ToolCall("call-1", "function", ProductFactsTool.TOOL_NAME, "{}"))).build(),
                org.springframework.ai.chat.messages.ToolResponseMessage.builder()
                        .responses(List.of(new org.springframework.ai.chat.messages.ToolResponseMessage.ToolResponse(
                                "call-1", ProductFactsTool.TOOL_NAME, "旧商品事实Prod888"))).build(),
                new AssistantMessage("第一轮最终回答"),
                new UserMessage("第二轮问题"),
                new AssistantMessage("第二轮回答"),
                new UserMessage("当前问题"));

        hook.beforeModel(messages, config());

        org.mockito.ArgumentCaptor<Prompt> promptCaptor = org.mockito.ArgumentCaptor.forClass(Prompt.class);
        verify(delegate, times(1)).call(promptCaptor.capture());
        String promptText = promptCaptor.getValue().getInstructions().stream()
                .map(Message::getText).filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.joining("\n"));
        org.junit.jupiter.api.Assertions.assertFalse(promptText.contains("旧商品事实Prod888"), promptText);
        org.junit.jupiter.api.Assertions.assertFalse(promptText.contains(ProductFactsTool.TOOL_NAME), promptText);
        org.junit.jupiter.api.Assertions.assertTrue(promptText.contains("第一轮最终回答"), promptText);
    }

    private static ConversationSummaryHook hook(ChatModel delegate) {
        return new ConversationSummaryHook(new SummaryChatModel(delegate, "summary-model"), 1, 2, 1, "压缩摘要");
    }

    private static RunnableConfig config() {
        return RunnableConfig.builder().threadId("summary-test").build();
    }

    private static ChatResponse summaryResponse(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
