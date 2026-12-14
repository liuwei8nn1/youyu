package com.youyu.ai.support;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

/**
 * 测试专用 ChatModel：不打网络、不花钱，返回固定文本 + 固定 usage，并保留最后一次 Prompt 便于断言。
 * <p>
 * 流式支持两种形态：单个整块回答，或「多片段 + 可选断流」，后者用来覆盖 SSE 增量与 PARTIAL 结算。
 * 只在 {@code src/test/java} 下存在，生产的 jar 里检索不到。
 */
public class MockChatModel implements ChatModel {

    private final String answer;
    private final int promptTokens;
    private final int completionTokens;
    private final RuntimeException failure;
    private final List<String> streamChunks;
    private final RuntimeException streamFailure;
    private volatile Prompt lastPrompt;

    public MockChatModel(String answer) {
        this(answer, 12, 8, null, null, null);
    }

    public MockChatModel(String answer, int promptTokens, int completionTokens) {
        this(answer, promptTokens, completionTokens, null, null, null);
    }

    public MockChatModel(String answer, int promptTokens, int completionTokens, RuntimeException failure) {
        this(answer, promptTokens, completionTokens, failure, null, null);
    }

    private MockChatModel(String answer, int promptTokens, int completionTokens, RuntimeException failure,
                          List<String> streamChunks, RuntimeException streamFailure) {
        this.answer = answer;
        this.promptTokens = promptTokens;
        this.completionTokens = completionTokens;
        this.failure = failure;
        this.streamChunks = streamChunks;
        this.streamFailure = streamFailure;
    }

    /** 同步调用直接抛异常 */
    public static MockChatModel failing(RuntimeException failure) {
        return new MockChatModel("", 0, 0, failure, null, null);
    }

    /** 按片段流式返回，末片段带 usage */
    public static MockChatModel streaming(List<String> chunks, int promptTokens, int completionTokens) {
        return new MockChatModel("", promptTokens, completionTokens, null, chunks, null);
    }

    /** 按片段流式返回（末片段带 usage）后断流（用于 PARTIAL 场景：吐过字、拿得到 usage） */
    public static MockChatModel streamingThenFailing(List<String> chunks, int promptTokens,
                                                     int completionTokens, RuntimeException failure) {
        return new MockChatModel("", promptTokens, completionTokens, null, chunks, failure);
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        this.lastPrompt = prompt;
        if (failure != null) {
            throw failure;
        }
        return new ChatResponse(List.of(new Generation(new AssistantMessage(answer))),
                metadata(promptTokens, completionTokens));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        if (streamChunks == null) {
            return Flux.just(call(prompt));
        }
        this.lastPrompt = prompt;
        List<ChatResponse> responses = new ArrayList<>(streamChunks.size());
        for (int i = 0; i < streamChunks.size(); i++) {
            boolean last = i == streamChunks.size() - 1;
            responses.add(new ChatResponse(List.of(new Generation(new AssistantMessage(streamChunks.get(i)))),
                    last ? metadata(promptTokens, completionTokens) : ChatResponseMetadata.builder().build()));
        }
        Flux<ChatResponse> flux = Flux.fromIterable(responses);
        return streamFailure == null ? flux : flux.concatWith(Flux.error(streamFailure));
    }

    private ChatResponseMetadata metadata(int promptTokens, int completionTokens) {
        return ChatResponseMetadata.builder()
                .usage(new DefaultUsage(promptTokens, completionTokens))
                .build();
    }

    public Prompt getLastPrompt() {
        return lastPrompt;
    }
}
