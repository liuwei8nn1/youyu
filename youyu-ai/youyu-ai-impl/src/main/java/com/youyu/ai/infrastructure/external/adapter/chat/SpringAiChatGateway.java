package com.youyu.ai.infrastructure.external.adapter.chat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;
import com.youyu.ai.domain.model.StreamChunk;
import com.youyu.ai.domain.repository.ChatGateway;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.function.Consumer;

/**
 * 基于 Spring AI 的模型调用适配器（实现 {@link ChatGateway}）。
 * <p>
 * 这里是整个 AI 模块唯一出现 {@code ChatClient} 的地方：上层只看到自己的 {@link ChatRequest} /
 * {@link ChatResult}，换厂商只影响本包。
 * <p>
 * 客户端按 {@code provider_code} 缓存：配置没变就复用，{@code config_version} 变了原地替换；
 * 容量上限与空闲淘汰交给 Caffeine —— 某个 provider 被删掉后不再有人访问它，到期自然回收，不需要额外的失效广播。
 */
@Slf4j
@Component
public class SpringAiChatGateway implements ChatGateway {

    /** 连通性探测的最小提示词，不产生业务含义 */
    private static final String PING_PROMPT = "ping";

    /** 探测只让它回 1 个 token，少花钱 */
    private static final int PING_MAX_TOKENS = 1;

    /** 客户端数量上限：按 provider 计，几十个量级，超了淘汰最久未用的 */
    private static final int MAX_CACHED_CLIENTS = 32;

    /** 空闲多久回收：provider 下线后，没人再按它取客户端，到期即释放连接池 */
    private static final Duration CLIENT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    @Resource
    private ChatClientFactory chatClientFactory;

    private final Cache<String, CachedClient> clients = Caffeine.newBuilder()
            .maximumSize(MAX_CACHED_CLIENTS)
            .expireAfterAccess(CLIENT_IDLE_TIMEOUT)
            .recordStats()
            .build();

    @Override
    public ChatResult chat(AiProviderConfig config, ChatRequest request) {
        ChatClient client = clientOf(config);
        ChatClient.ChatClientRequestSpec spec = client.prompt().user(request.prompt());

        ChatOptions.Builder<?> options = ChatOptions.builder();
        options.model(request.model());
        if (request.temperature() != null) {
            options.temperature(request.temperature());
        }
        if (request.maxTokens() != null) {
            options.maxTokens(request.maxTokens());
        }
        // Spring AI 2.0 的 options 收的是 Builder，不是 build 后的对象
        spec = spec.options(options);

        return toResult(spec.call().chatResponse(), request.model());
    }

    @Override
    public void chatStream(AiProviderConfig config, ChatRequest request, Consumer<StreamChunk> onChunk) {
        ChatClient client = clientOf(config);
        ChatClient.ChatClientRequestSpec spec = client.prompt().user(request.prompt());

        ChatOptions.Builder<?> options = ChatOptions.builder();
        options.model(request.model());
        if (request.temperature() != null) {
            options.temperature(request.temperature());
        }
        if (request.maxTokens() != null) {
            options.maxTokens(request.maxTokens());
        }
        spec = spec.options(options);

        // OpenAI 兼容实现在末块回 usage（stream_options.include_usage），部分厂商不回，上层兜底。
        // 文本与 usage 分开处理：个别厂商会在同一块里既给文本又给 usage，写成互斥分支会丢最后几个字。
        // timeout 必须有：没有它，厂商 hang 住时虚拟线程会一直等，账本也永远停在 RUNNING。
        spec.stream().chatResponse()
                .timeout(Duration.ofMillis(config.getTimeoutMs()))
                .doOnNext(response -> {
                    String text = response.getResult() == null ? "" : response.getResult().getOutput().getText();
                    Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
                    if (text != null && !text.isEmpty()) {
                        onChunk.accept(StreamChunk.text(text));
                    }
                    if (usage != null && (usage.getPromptTokens() != null || usage.getCompletionTokens() != null)) {
                        onChunk.accept(StreamChunk.usage("", usage.getPromptTokens(), usage.getCompletionTokens()));
                    }
                })
                .blockLast();
    }

    @Override
    public ChatResult ping(AiProviderConfig config) {
        ChatClient client = clientOf(config);
        ChatResponse response = client.prompt().user(PING_PROMPT)
                .options(ChatOptions.builder().maxTokens(PING_MAX_TOKENS))
                .call().chatResponse();
        return toResult(response, config.getModel());
    }

    /**
     * 取（必要时构建）某个提供商的客户端：版本一致直接复用，变了原地替换。
     * <p>
     * {@code asMap().compute} 对同一个 key 是原子的，并发首次请求只会构建一次，不需要额外加锁。
     */
    private ChatClient clientOf(AiProviderConfig config) {
        CachedClient cached = clients.asMap().compute(config.getProviderCode(), (code, old) -> {
            if (old != null && old.configVersion() == config.getConfigVersion()) {
                return old;
            }
            ChatClient client = chatClientFactory.create(config);
            log.info("AI 提供商客户端已构建: code={}, model={}, version={}", config.getProviderCode(),
                    config.getModel(), config.getConfigVersion());
            return new CachedClient(config.getConfigVersion(), client);
        });
        return cached.client();
    }

    private ChatResult toResult(ChatResponse response, String model) {
        String content = response.getResult() == null ? "" : response.getResult().getOutput().getText();
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        if (usage == null) {
            // 个别 OpenAI 兼容实现对非流式请求也可能不回 usage；记 0 而不是估算
            log.debug("模型未返回 usage，token 记 0: model={}", model);
        }
        int promptTokens = usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
        int completionTokens = usage == null || usage.getCompletionTokens() == null ? 0
                : usage.getCompletionTokens();
        return new ChatResult(content, model, promptTokens, completionTokens);
    }

    private record CachedClient(long configVersion, ChatClient client) {
    }
}
