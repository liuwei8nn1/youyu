package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * 本次模型请求的兜底窗口：只保留最近 {@code windowSize} 条历史消息（从用户提问边界起头），
 * 再接本轮提问；首个用户提问始终保留（与摘要 Hook 保留首条提问的策略一致）。
 * <p>
 * 工具循环中最后一次模型请求的末尾可能是 AssistantMessage(tool_calls) 之后的 ToolResponseMessage，
 * 所以不能假设「最后一条是用户提问」：这里以最后一个 UserMessage 为界，把「本轮提问 + 之后的
 * 工具调用链（assistant tool_calls → tool 响应）」整段保留，窗口只作用于之前的已完成轮次；
 * 裁剪边界只落在 UserMessage 上，不会产生孤立的 ToolResponseMessage。
 * <p>
 * 会话的长期上下文由 {@link ConversationSummaryHook} 在状态里做摘要压缩，摘要 SystemMessage
 * 已由 {@link RequestContextInterceptor} 折叠进最前面的系统提示，不参与这里的条数裁剪。
 * 本拦截器只在极端情况下做请求级硬上限，不碰图状态。
 */
class ContextWindowInterceptor extends ModelInterceptor {

    private final int windowSize;

    ContextWindowInterceptor(int windowSize) {
        this.windowSize = windowSize;
    }

    @Override
    public String getName() {
        return "ContextWindow";
    }

    @Override
    public ModelResponse interceptModel(ModelRequest request, ModelCallHandler handler) {
        List<Message> all = request.getMessages();
        if (windowSize <= 0 || all == null || all.size() <= 1) {
            return handler.call(request);
        }
        int currentTurnStart = lastUserIndex(all);
        // 没有任何用户消息时无法确定工具调用配对边界，宁可不裁也不能造出孤立工具响应
        if (currentTurnStart < 0) {
            return handler.call(request);
        }
        List<Message> history = all.subList(0, currentTurnStart);
        List<Message> currentExchange = all.subList(currentTurnStart, all.size());
        if (history.isEmpty()) {
            return handler.call(request);
        }
        int from = Math.max(0, history.size() - windowSize);
        // 窗口按条数截断可能从一轮中间开始，丢掉开头的非用户消息，保证裁剪边界落在用户提问上
        while (from < history.size() && !(history.get(from) instanceof UserMessage)) {
            from++;
        }
        if (from == 0 && history.get(0) instanceof UserMessage) {
            // 整段历史都在窗口内且以提问起头，无需裁剪
            return handler.call(request);
        }
        List<Message> kept = new ArrayList<>();
        for (Message message : history) {
            if (message instanceof SystemMessage) {
                kept.add(message);
            }
        }
        // 首个用户提问始终保留（历史前面可能残留 SystemMessage，不能只看 history[0]）
        int firstUserIndex = firstUserIndex(history);
        if (firstUserIndex >= 0 && from != firstUserIndex) {
            kept.add(history.get(firstUserIndex));
        }
        if (from < history.size()) {
            kept.addAll(history.subList(from, history.size()));
        }
        kept.addAll(currentExchange);
        return handler.call(ModelRequest.builder(request).messages(kept).build());
    }

    private static int firstUserIndex(List<Message> messages) {
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i) instanceof UserMessage) {
                return i;
            }
        }
        return -1;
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
