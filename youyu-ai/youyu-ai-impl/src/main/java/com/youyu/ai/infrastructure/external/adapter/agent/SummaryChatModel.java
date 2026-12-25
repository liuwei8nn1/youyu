package com.youyu.ai.infrastructure.external.adapter.agent;

import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

/**
 * 摘要专用的 {@link ChatModel} 包装：
 * <ul>
 *   <li>记录摘要调用的 usage 到当前线程绑定的 {@link SummaryUsageTracker}，供本轮账本累加；</li>
 *   <li>模型抛异常或返回空摘要时打失败标记，由外层 Hook 判定后放弃压缩，避免把失败文本当摘要写进状态。</li>
 * </ul>
 * 通过 {@link ThreadLocal} 绑定当前执行上下文，Hook 实例跨会话共享也不会串号。
 */
class SummaryChatModel implements ChatModel {

    private final ChatModel delegate;
    /** 摘要实际调用的模型名（与所选模型一致；为空则沿用 prompt 自带的模型参数） */
    private final String model;
    private final ThreadLocal<SummaryUsageTracker> current = new ThreadLocal<>();

    SummaryChatModel(ChatModel delegate, String model) {
        this.delegate = delegate;
        this.model = model;
    }

    void bind(SummaryUsageTracker tracker) {
        current.set(tracker);
    }

    void unbind() {
        current.remove();
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        SummaryUsageTracker tracker = current.get();
        try {
            if (delegate == null) {
                throw new IllegalStateException("会话摘要模型未配置");
            }
            long startMs = System.currentTimeMillis();
            ChatResponse response = delegate.call(withModel(prompt));
            long elapsedMs = Math.max(0L, System.currentTimeMillis() - startMs);
            if (tracker != null) {
                recordUsage(tracker, response, elapsedMs);
            }
            String text = response == null || response.getResult() == null
                    || response.getResult().getOutput() == null
                    ? null
                    : response.getResult().getOutput().getText();
            if (!StringUtils.hasText(text) && tracker != null) {
                tracker.markFailed();
            }
            return response;
        } catch (RuntimeException e) {
            if (tracker != null) {
                tracker.markFailed();
            }
            throw e;
        }
    }

    private Prompt withModel(Prompt prompt) {
        if (!StringUtils.hasText(model) || prompt == null) {
            return prompt;
        }
        return new Prompt(prompt.getInstructions(), ToolCallingChatOptions.builder().model(model).build());
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        if (delegate == null) {
            return Flux.error(new IllegalStateException("会话摘要模型未配置"));
        }
        return delegate.stream(prompt);
    }

    private static void recordUsage(SummaryUsageTracker tracker, ChatResponse response, long elapsedMs) {
        if (response == null || response.getMetadata() == null
                || response.getMetadata().getUsage() == null) {
            return;
        }
        Usage usage = response.getMetadata().getUsage();
        tracker.record(usage.getPromptTokens(), usage.getCompletionTokens(), elapsedMs);
    }
}