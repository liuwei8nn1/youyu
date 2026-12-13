package com.youyu.ai.support;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 测试专用 ChatModel：不打网络、不花钱，返回固定文本 + 固定 usage，并保留最后一次 Prompt 便于断言。
 * <p>
 * 只在 {@code src/test/java} 下存在，生产的 jar 里检索不到。
 */
public class MockChatModel implements ChatModel {

    private final String answer;
    private final int promptTokens;
    private final int completionTokens;
    private final RuntimeException failure;
    private volatile Prompt lastPrompt;

    public MockChatModel(String answer) {
        this(answer, 12, 8, null);
    }

    public MockChatModel(String answer, int promptTokens, int completionTokens) {
        this(answer, promptTokens, completionTokens, null);
    }

    public MockChatModel(String answer, int promptTokens, int completionTokens, RuntimeException failure) {
        this.answer = answer;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.failure = failure;
    }

    public static MockChatModel failing(RuntimeException failure) {
        return new MockChatModel("", 0, 0, failure);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        this.lastPrompt = prompt;
        if (failure != null) {
            throw failure;
        }
        ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                .usage(new DefaultUsage(promptTokens, completionTokens))
                .build();
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))), metadata);
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        return Flux.just(call(prompt));
    }

    public Prompt getLastPrompt() {
        return lastPrompt;
    }
}
