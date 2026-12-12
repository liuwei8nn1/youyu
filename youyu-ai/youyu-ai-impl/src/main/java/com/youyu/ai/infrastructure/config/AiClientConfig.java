package com.youyu.ai.infrastructure.config;

import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import com.openai.core.http.HttpClient;
import io.micrometer.observation.ObservationRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;
import jakarta.annotation.Resource;

/**
 * AI 客户端配置 - 多提供商（统一 OpenAI 兼容协议）
 * <p>
 * 所有提供商都通过 OpenAI 官方 SDK 访问，包括通义千问（走 DashScope 的 compatible-mode 端点）。
 * 这样不再需要按厂商维护两套客户端，新增厂商只需要在配置里加一个 base-url。
 * <p>
 * 重试交给 OpenAI SDK 自身（默认 2 次），不再注入 Spring 的 RetryTemplate；
 * Tool Calling 与可观测性仍由 Spring AI 的 ToolCallingManager / ObservationRegistry 承担。
 */
@Slf4j
@Configuration
public class AiClientConfig {

    /** 未显式配置 base-url 时的默认值 */
    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";

    @Resource
    private AiProvidersConfig providersConfig;
    /** 工具调用管理器（由 Spring AI 自动配置提供） */
    @Resource
    private ToolCallingManager toolCallingManager;
    /** 监控注册表（由 Spring Boot Actuator 提供） */
    @Resource
    private ObservationRegistry observationRegistry;

    /**
     * 创建所有 AI 提供商的 ChatClient
     * <p>
     * 返回一个 Map，key 为提供商名称，value 为对应的 ChatClient
     * 业务层可以通过注入 Map 来动态选择不同提供商
     *
     * @return Map<String, ChatClient> 提供商名称 -> ChatClient 映射
     */
    @Bean
    public Map<String, ChatClient> chatClients() {
        log.info("开始初始化 AI 客户端配置，提供商数量: {}", providersConfig.getProviders().size());

        Map<String, ChatClient> clients = new HashMap<>();

        providersConfig.getProviders().forEach((name, provider) -> {
            if (!StringUtils.hasText(provider.getApiKey())) {
                log.warn("AI 提供商 [{}] 未配置 api-key，跳过", name);
                return;
            }
            try {
                clients.put(name, createClient(provider));
                log.info("AI 提供商 [{}] 初始化成功，模型: {}", name, provider.getModel());
            } catch (Exception e) {
                log.error("AI 提供商 [{}] 初始化失败: {}", name, e.getMessage());
            }
        });

        log.info("AI 客户端初始化完成，可用提供商数量: {}", clients.size());
        return clients;
    }

    /**
     * 根据配置创建 ChatClient（OpenAI 兼容协议）
     *
     * @param provider 提供商配置
     * @return ChatClient 实例
     */
    private ChatClient createClient(AiProvidersConfig.ProviderConfig provider) {
        String baseUrl = StringUtils.hasText(provider.getBaseUrl())
            ? provider.getBaseUrl()
            : DEFAULT_BASE_URL;

        HttpClient httpClient = SpringAiOpenAiHttpClient.builder()
            .observationRegistry(observationRegistry)
            .build();

        OpenAIClient openAiClient = new OpenAIClientImpl(ClientOptions.builder()
            .apiKey(provider.getApiKey())
            .baseUrl(baseUrl)
            .httpClient(httpClient)
            .build());

        OpenAiChatOptions options = OpenAiChatOptions.builder()
            .model(provider.getModel())
            .temperature(0.7)
            .build();

        OpenAiChatModel chatModel = OpenAiChatModel.builder()
            .openAiClient(openAiClient)
            .options(options)
            .toolCallingManager(toolCallingManager)
            .observationRegistry(observationRegistry)
            .build();

        return ChatClient.create(chatModel);
    }
}
