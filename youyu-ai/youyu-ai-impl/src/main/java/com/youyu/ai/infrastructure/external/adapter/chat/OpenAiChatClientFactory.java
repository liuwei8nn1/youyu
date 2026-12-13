package com.youyu.ai.infrastructure.external.adapter.chat;

import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientAsync;
import com.openai.client.OpenAIClientAsyncImpl;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.http.HttpClient;
import com.youyu.ai.domain.model.AiProviderConfig;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 生产用 ChatClient 工厂：所有提供商统一走 OpenAI 兼容协议。
 * <p>
 * 重试交给 OpenAI SDK 自身；Tool Calling 与可观测性仍由 Spring AI 的
 * {@link ToolCallingManager} / {@link ObservationRegistry} 承担。
 * 表里的 {@code timeout_ms} / {@code max_retries} 由 AI-05（超时、重试与降级链）接管，本类暂不消费。
 */
@Slf4j
@Component
public class OpenAiChatClientFactory implements ChatClientFactory {

    /** 未显式配置 base-url 时的默认值 */
    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    @Resource
    private ToolCallingManager toolCallingManager;

    @Resource
    private ObservationRegistry observationRegistry;

    /** HTTP 客户端与 provider 无关，建一次共用；每个 provider 各建一个会白占连接池与线程 */
    private HttpClient httpClient;

    @PostConstruct
    void initHttpClient() {
        this.httpClient = SpringAiOpenAiHttpClient.builder()
                .observationRegistry(observationRegistry)
                .build();
    }

    @Override
    public ChatClient create(AiProviderConfig config) {
        String baseUrl = StringUtils.hasText(config.getBaseUrl())
                ? config.getBaseUrl()
                : DEFAULT_BASE_URL;

        ClientOptions clientOptions = ClientOptions.builder()
                .apiKey(config.getApiKey())
                .baseUrl(baseUrl)
                .httpClient(httpClient)
                .build();
        OpenAIClient openAiClient = new OpenAIClientImpl(clientOptions);
        // Spring AI 2.0 的 build() 会同时准备同步与异步客户端；
        // 只给同步客户端时它会用 builder 里为空的 apiKey 自己建一个，直接抛「必须指定凭据」
        OpenAIClientAsync openAiClientAsync = new OpenAIClientAsyncImpl(clientOptions);

        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(config.getModel())
                .temperature(0.7)
                .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiClient(openAiClient)
                .openAiClientAsync(openAiClientAsync)
                .options(options)
                .toolCallingManager(toolCallingManager)
                .observationRegistry(observationRegistry)
                .build();

        log.info("初始化 AI 提供商: code={}, model={}, baseUrl={}", config.getProviderCode(),
                config.getModel(), baseUrl);
        return ChatClient.create(chatModel);
    }
}
