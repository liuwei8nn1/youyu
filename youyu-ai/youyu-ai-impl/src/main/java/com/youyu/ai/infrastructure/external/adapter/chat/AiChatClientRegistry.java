package com.youyu.ai.infrastructure.external.adapter.chat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import com.openai.client.OpenAIClientAsyncImpl;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.http.HttpClient;
import com.youyu.ai.api.constant.vendor.VendorParams;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.common.util.JacksonJsonUtil;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * 提供商 ChatClient 注册表：整个 AI 模块唯一构建 {@link ChatClient} 的地方。
 * <p>
 * 目前只支持 OpenAI 兼容协议，所以不在「提供商类型」上做抽象：
 * 表里的每一项都按同一套 OpenAI 兼容参数建客户端，模型编码由每次请求的 {@code ChatOptions.model} 指定
 * （提供商不再持有默认模型）。
 * <p>
 * 客户端按 {@code provider_code} 缓存：配置没变就复用，{@code config_version} 变了原地替换；
 * 容量上限与空闲淘汰交给 Caffeine —— provider 被删后没人再访问它，到期自然回收。
 * <p>
 * 工具执行从 Spring AI 2.0 起归 {@code ChatClient} 的 ToolCallingAdvisor 管，
 * 这里不再向模型注入 {@code ToolCallingManager}（该 setter 在 2.0 已废弃）。
 */
@Slf4j
@Component
public class AiChatClientRegistry {

    /** 连通性探测的最小提示词，不产生业务含义 */
    private static final String PING_PROMPT = "ping";

    /** 探测只让它回 1 个 token，少花钱 */
    private static final int PING_MAX_TOKENS = 1;

    /** 未显式配置 base-url 时的默认值 */
    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    /** 客户端数量上限：按 provider 计，几十个量级，超了淘汰最久未用的 */
    private static final int MAX_CACHED_CLIENTS = 32;

    /** 空闲多久回收：provider 下线后，没人再按它取客户端，到期即释放连接池 */
    private static final Duration CLIENT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    @Resource
    private ObservationRegistry observationRegistry;

    /** HTTP 客户端与 provider 无关，建一次共用；每个 provider 各建一个会白占连接池与线程 */
    private HttpClient httpClient;

    private final Cache<String, CachedClient> clients = Caffeine.newBuilder()
            .maximumSize(MAX_CACHED_CLIENTS)
            .expireAfterAccess(CLIENT_IDLE_TIMEOUT)
            .recordStats()
            .build();

    @PostConstruct
    void initHttpClient() {
        this.httpClient = SpringAiOpenAiHttpClient.builder()
                .observationRegistry(observationRegistry)
                .build();
    }

    /** 共享 HTTP 客户端（同包 {@link EmbeddingClientRegistry} 复用同一连接池与观测口径） */
    HttpClient sharedHttpClient() {
        return httpClient;
    }

    /** 共享观测注册表（同包 {@link EmbeddingClientRegistry} 建模型时复用） */
    ObservationRegistry sharedObservationRegistry() {
        return observationRegistry;
    }

    /**
     * 取（必要时构建）某个提供商的客户端：版本一致直接复用，变了原地替换。
     * <p>
     * {@code asMap().compute} 对同一个 key 是原子的，并发首次请求只会构建一次，不需要额外加锁。
     */
    public ChatClient clientOf(AiProviderConfig config) {
        return cachedOf(config).client();
    }

    /**
     * 取（必要时构建）某个提供商的底层模型：会话摘要 Hook 需要直接 {@code call} 模型，
     * 与 {@link #clientOf} 共用同一缓存项，不会为同一提供商重复建连接池。
     */
    public ChatModel chatModelOf(AiProviderConfig config) {
        return cachedOf(config).chatModel();
    }

    private CachedClient cachedOf(AiProviderConfig config) {
        return clients.asMap().compute(config.getProviderCode(), (code, old) -> {
            if (old != null && old.configVersion() == config.getConfigVersion()) {
                return old;
            }
            ChatModel chatModel = createChatModel(config);
            ChatClient client = ChatClient.create(chatModel);
            log.info("AI 提供商客户端已构建: code={}, version={}", config.getProviderCode(),
                    config.getConfigVersion());
            return new CachedClient(config.getConfigVersion(), client, chatModel);
        });
    }

    /**
     * 连通性探测：用指定 CHAT 模型真打一次，只回 1 个 token。失败由调用方转成页面展示结果，这里不吞异常。
     */
    public void ping(AiProviderConfig config, String model) {
        clientOf(config).prompt()
                .user(PING_PROMPT)
                .options(ChatOptions.builder().model(model).maxTokens(PING_MAX_TOKENS))
                .call()
                .chatResponse();
    }

    /**
     * 按提供商配置构建客户端。
     * <p>
     * 单测在本包内覆写此方法注入 {@code MockChatModel}，避免为测试在公共 API 上开口子。
     */
    protected ChatModel createChatModel(AiProviderConfig config) {
        String baseUrl = StringUtils.hasText(config.getBaseUrl())
                ? config.getBaseUrl()
                : DEFAULT_BASE_URL;

        ClientOptions clientOptions = ClientOptions.builder()
                .apiKey(config.getApiKey())
                .baseUrl(baseUrl)
                // 表里的 timeout_ms 同时约束非流式调用：没有它，厂商 hang 住时请求线程会一直等
                .timeout(Duration.ofMillis(config.getTimeoutMs()))
                .httpClient(httpClient)
                .build();
        OpenAIClient openAiClient = new OpenAIClientImpl(clientOptions);
        // Spring AI 2.0 的 build() 会同时准备同步与异步客户端；
        // 只给同步客户端时它会用 builder 里为空的 apiKey 自己建一个，直接抛「必须指定凭据」
        OpenAIClientAsync openAiClientAsync = new OpenAIClientAsyncImpl(clientOptions);

        // 厂商参数里的 streamUsage 优先；未声明时保持开启，避免 token 静默丢失
        boolean streamUsage = resolveStreamUsage(config);
        // 提供商不再持有默认模型：默认选项只放与模型无关的协议参数，
        // 不设 temperature 默认值：场景路由留空时不下发该参数，由模型自身默认决定，
        // 兼容不支持 temperature 的模型；每次调用必须通过 ChatOptions.model(...) 传入模型配置中的 modelCode
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                // OpenAI 兼容协议只有 stream_options.include_usage=true 才在最后一个 chunk 返回 usage；
                // Spring AI 2.0.3 默认已开启，这里显式声明避免升级后默认值变化导致 token 静默丢失
                .streamUsage(streamUsage)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(openAiClientAsync)
                .options(options)
                .observationRegistry(observationRegistry)
                .build();

        log.info("初始化 AI 提供商客户端: code={}, baseUrl={}", config.getProviderCode(), baseUrl);
        return chatModel;
    }

    /**
     * 从厂商参数里取 streamUsage；未配置或解析失败时默认开启。
     */
    private boolean resolveStreamUsage(AiProviderConfig config) {
        if (config == null || !StringUtils.hasText(config.getVendorParams())) {
            return true;
        }
        try {
            VendorParams params = JacksonJsonUtil.fromJson(config.getVendorParams(), VendorParams.class);
            return params.getStreamUsage() == null || params.getStreamUsage();
        } catch (RuntimeException e) {
            log.warn("AI 厂商参数解析失败，streamUsage 按默认开启: vendor={}", config.getVendor(), e);
            return true;
        }
    }

    private record CachedClient(long configVersion, ChatClient client, ChatModel chatModel) {
    }
}
