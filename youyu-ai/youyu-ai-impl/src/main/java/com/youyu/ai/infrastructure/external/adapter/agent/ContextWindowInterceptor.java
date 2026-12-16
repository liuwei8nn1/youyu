package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.agent.interceptor.ModelCallHandler;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelInterceptor;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelRequest;
import com.alibaba.cloud.ai.graph.agent.interceptor.ModelResponse;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * 本次模型请求的兜底窗口：只保留最近 {@code windowSize} 条历史消息（首条不是用户消息则裁到用户消息起头），
 * 再接本轮提问；首个用户提问始终保留（与摘要 Hook 保留首条提问的策略一致）。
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
        Message current = all.get(all.size() - 1);
        List<Message> history = all.subList(0, all.size() - 1);
        int from = Math.max(0, history.size() - windowSize);
        // 窗口按条数截断可能从一轮中间开始，丢掉开头的非用户消息，保证上下文以用户提问起头
        while (from < history.size() && !(history.get(from) instanceof UserMessage)) {
            from++;
        }
        if (from == 0) {
            return handler.call(request);
        }
        List<Message> kept = new ArrayList<>();
        if (!history.isEmpty() && history.get(0) instanceof UserMessage) {
            kept.add(history.get(0));
        }
        kept.addAll(history.subList(from, history.size()));
        kept.add(current);
        return handler.call(ModelRequest.builder(request).messages(kept).build());
    }
}