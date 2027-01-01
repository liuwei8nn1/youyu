package com.youyu.ai.infrastructure.external.adapter.agent;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 已完成轮次的商品工具调用 / 响应过滤：
 * 商品事实只在「当前消息」的请求上下文里有效（F-A3），历史商品工具响应不会随请求携带商品 ID，
 * 跨轮保留会让模型把旧商品的上架 / 库存 / 卖点信息误当成当前商品事实。
 * <p>
 * 只过滤最后一个用户提问之前的已完成轮次，当前轮完整工具链（assistant tool_calls → tool 响应）
 * 原样保留；正常用户 / 助手问答消息不受影响。
 */
final class ConversationToolHistoryFilter {

    private ConversationToolHistoryFilter() {
    }

    static List<Message> stripCompletedProductTools(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return messages;
        }
        int currentTurnStart = lastUserIndex(messages);
        if (currentTurnStart <= 0) {
            return messages;
        }
        Set<String> productCallIds = new HashSet<>();
        List<Message> result = new ArrayList<>(messages.size());
        boolean changed = false;
        for (int i = 0; i < currentTurnStart; i++) {
            Message message = messages.get(i);
            if (message instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                List<AssistantMessage.ToolCall> productCalls = new ArrayList<>();
                List<AssistantMessage.ToolCall> otherCalls = new ArrayList<>();
                for (AssistantMessage.ToolCall call : assistant.getToolCalls()) {
                    if (ToolPayloadPolicy.isWhitelistedTool(call.name())) {
                        productCalls.add(call);
                        productCallIds.add(call.id());
                    } else {
                        otherCalls.add(call);
                    }
                }
                if (!productCalls.isEmpty()) {
                    changed = true;
                    if (otherCalls.isEmpty() && !StringUtils.hasText(assistant.getText())) {
                        // 仅发起商品工具调用且无正文的助手消息整条移除
                        continue;
                    }
                    result.add(assistant.mutate().toolCalls(otherCalls).build());
                    continue;
                }
            }
            if (message instanceof ToolResponseMessage toolResponse) {
                List<ToolResponseMessage.ToolResponse> keptResponses = new ArrayList<>();
                boolean removed = false;
                for (ToolResponseMessage.ToolResponse response : toolResponse.getResponses()) {
                    if (ToolPayloadPolicy.isWhitelistedTool(response.name())
                            || (response.id() != null && productCallIds.contains(response.id()))) {
                        removed = true;
                    } else {
                        keptResponses.add(response);
                    }
                }
                if (removed) {
                    changed = true;
                    if (!keptResponses.isEmpty()) {
                        result.add(ToolResponseMessage.builder()
                                .responses(keptResponses)
                                .metadata(toolResponse.getMetadata())
                                .build());
                    }
                    continue;
                }
            }
            result.add(message);
        }
        if (!changed) {
            return messages;
        }
        result.addAll(messages.subList(currentTurnStart, messages.size()));
        return result;
    }

    private static int lastUserIndex(List<Message> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i) instanceof UserMessage) {
                return i;
            }
        }
        return -1;
    }
}
