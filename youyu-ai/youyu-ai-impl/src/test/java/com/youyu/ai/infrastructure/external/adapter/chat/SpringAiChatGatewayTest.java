package com.youyu.ai.infrastructure.external.adapter.chat;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;
import com.youyu.ai.support.MockChatModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 模型网关：参数确实下发、usage 正确透出、客户端按 config_version 缓存。
 */
class SpringAiChatGatewayTest {

    @Test
    @DisplayName("参数下发与 usage 透出")
    void passesOptionsAndReturnsUsage() {
        MockChatModel model = new MockChatModel("生成结果", 120, 80);
        SpringAiChatGateway gateway = gateway(model, new AtomicInteger());

        ChatResult result = gateway.chat(config(1L),
                new ChatRequest("override-model", 0.2, 256, "写一段介绍"));

        assertEquals("生成结果", result.content());
        assertEquals("override-model", result.model());
        assertEquals(120, result.promptTokens());
        assertEquals(80, result.completionTokens());
        assertEquals("override-model", model.getLastPrompt().getOptions().getModel());
        assertEquals(0.2, model.getLastPrompt().getOptions().getTemperature());
        assertEquals(256, model.getLastPrompt().getOptions().getMaxTokens());
    }

    @Test
    @DisplayName("配置版本不变复用客户端，版本变化才重建")
    void rebuildsOnlyWhenVersionChanges() {
        AtomicInteger builds = new AtomicInteger();
        SpringAiChatGateway gateway = gateway(new MockChatModel("ok"), builds);
        ChatRequest request = new ChatRequest("model", null, null, "hi");

        gateway.chat(config(1L), request);
        gateway.chat(config(1L), request);
        assertEquals(1, builds.get(), "版本未变化时不应重建客户端");

        gateway.chat(config(2L), request);
        assertEquals(2, builds.get(), "config_version 变化后必须重建");
    }

    @Test
    @DisplayName("连通性探测返回模型结果")
    void pingReturnsResult() {
        MockChatModel model = new MockChatModel("pong", 3, 1);
        SpringAiChatGateway gateway = gateway(model, new AtomicInteger());

        assertEquals("pong", gateway.ping(config(1L)).content());
    }

    private SpringAiChatGateway gateway(MockChatModel model, AtomicInteger builds) {
        SpringAiChatGateway gateway = new SpringAiChatGateway();
        ChatClientFactory factory = config -> {
            builds.incrementAndGet();
            return ChatClient.create(model);
        };
        ReflectionTestUtils.setField(gateway, "chatClientFactory", factory);
        return gateway;
    }

    private AiProviderConfig config(long version) {
        return AiProviderConfig.restore("mock", "Mock", "https://example.com/v1", "base-model",
                "sk-1234567890", true, true, 30_000, 2, 150, 600, version);
    }
}
