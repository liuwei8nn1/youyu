package com.youyu.ai.infrastructure.external.adapter.chat;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.support.MockChatModel;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 客户端注册表：参数确实下发、usage 正确透出、客户端按 config_version 缓存。
 */
class AiChatClientRegistryTest {

    @Test
    @DisplayName("参数下发与 usage 透出")
    void passesOptionsAndReturnsUsage() {
        MockChatModel model = new MockChatModel("生成结果", 120, 80);
        AiChatClientRegistry registry = registry(model, new AtomicInteger());

        ChatResponse response = registry.clientOf(config(1L)).prompt()
                .user("写一段介绍")
                .options(ChatOptions.builder().model("override-model").temperature(0.2).maxTokens(256))
                .call()
                .chatResponse();

        assertNotNull(response);
        assertEquals("生成结果", response.getResult().getOutput().getText());
        assertEquals(120, response.getMetadata().getUsage().getPromptTokens());
        assertEquals(80, response.getMetadata().getUsage().getCompletionTokens());

        ChatOptions options = model.getLastPrompt().getOptions();
        assertEquals("override-model", options.getModel());
        assertEquals(0.2, options.getTemperature());
        assertEquals(256, options.getMaxTokens());
    }

    @Test
    @DisplayName("配置版本不变复用客户端，版本变化才重建")
    void rebuildsOnlyWhenVersionChanges() {
        AtomicInteger builds = new AtomicInteger();
        AiChatClientRegistry registry = registry(new MockChatModel("ok"), builds);

        registry.clientOf(config(1L));
        registry.clientOf(config(1L));
        registry.chatModelOf(config(1L));
        assertEquals(1, builds.get(), "版本未变化时不应重建客户端");

        registry.chatModelOf(config(2L));
        assertEquals(2, builds.get(), "config_version 变化后必须重建");
    }

    @Test
    @DisplayName("chatModelOf 与 clientOf 共用缓存项，供摘要 Hook 直接调用模型")
    void chatModelOfSharesCachedModel() {
        MockChatModel model = new MockChatModel("ok", 5, 3);
        AiChatClientRegistry registry = registry(model, new AtomicInteger());

        assertNotNull(registry.chatModelOf(config(1L)));
        assertEquals("ok", registry.chatModelOf(config(1L)).call(new org.springframework.ai.chat.prompt.Prompt("hi"))
                .getResult().getOutput().getText());
    }

    @Test
    @DisplayName("连通性探测只发 ping、只回 1 个 token")
    void pingSendsMinimalPrompt() {
        MockChatModel model = new MockChatModel("pong", 3, 1);
        AiChatClientRegistry registry = registry(model, new AtomicInteger());

        registry.ping(config(1L), "base-model");

        assertEquals("ping", model.getLastPrompt().getInstructions().get(0).getText());
        assertEquals("base-model", model.getLastPrompt().getOptions().getModel());
        assertEquals(1, model.getLastPrompt().getOptions().getMaxTokens());
    }

    @Test
    @DisplayName("默认选项不含 temperature：场景路由留空时由模型默认决定，兼容不支持该参数的模型")
    void defaultOptionsHaveNoTemperature() {
        AiChatClientRegistry registry = new AiChatClientRegistry();
        ReflectionTestUtils.setField(registry, "observationRegistry", ObservationRegistry.NOOP);
        registry.initHttpClient();

        ChatOptions defaults = registry.chatModelOf(config(1L)).getDefaultOptions();

        assertNotNull(defaults);
        assertNull(defaults.getTemperature());
    }

    /** 用匿名子类覆写构建入口，绕开真实 OpenAI 客户端 */
    private AiChatClientRegistry registry(MockChatModel model, AtomicInteger builds) {
        return new AiChatClientRegistry() {
            @Override
            protected ChatModel createChatModel(AiProviderConfig config) {
                builds.incrementAndGet();
                return model;
            }
        };
    }

    private AiProviderConfig config(long version) {
        return AiProviderConfig.restore("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}", version);
    }
}
