package com.youyu.ai.application.service;

import com.youyu.ai.domain.command.TextGenerateCmd;
import com.youyu.ai.domain.command.TextPolishCmd;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatGateway;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.support.RecordingCallRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 用例编排（不联网）：场景路由 → 提供商目录 → 模型网关 → 账本。
 * <p>
 * 重点：① 模型/参数确实来自路由与配置；② token 与成本取模型返回的 usage；
 * ③ 失败照常抛、账本记失败、记账故障不影响调用结果。
 */
class AiTextApplicationServiceTest {

    private static final int INPUT_PRICE_PER_1K = 150;
    private static final int OUTPUT_PRICE_PER_1K = 600;

    @Test
    @DisplayName("润色走 PRODUCT_DESC 路由并应用模型覆盖")
    void polishUsesSceneRouteAndModelOverride() {
        FakeGateway gateway = new FakeGateway(new ChatResult("润色后的文案", "override-model", 12, 8));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(gateway, ledger, config(),
                route("PRODUCT_DESC", "mock", "override-model", 0.2, 256));

        AiTextResult result = service.polishText(TextPolishCmd.create("原文本", "marketing", "zh", 100));

        assertEquals("润色后的文案", result.getContent());
        assertEquals("override-model", result.getModelName());
        assertEquals("override-model", gateway.lastRequest().model());
        assertEquals(0.2, gateway.lastRequest().temperature());
        assertEquals(256, gateway.lastRequest().maxTokens());

        AiCallRecord record = ledger.single();
        assertEquals("PRODUCT_DESC", record.getSceneCode());
        assertEquals("mock", record.getProviderCode());
        assertEquals("polish", record.getCallType());
        assertEquals("override-model", record.getModel());
        assertTrue(record.isSuccess());
    }

    @Test
    @DisplayName("token 取 usage，成本按单价整数计算")
    void tokensAndCostComeFromUsage() {
        FakeGateway gateway = new FakeGateway(new ChatResult("生成的文案", "base-model", 120, 80));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(gateway, ledger, config(), null);

        AiTextResult result = service.generateText(
                TextGenerateCmd.create("写一段介绍", "智能手表", "medium", 0.7, 300));

        assertEquals(200, result.getTokensUsed());
        AiCallRecord record = ledger.single();
        assertEquals(120, record.getPromptTokens());
        assertEquals(80, record.getCompletionTokens());
        assertEquals(200, record.totalTokens());
        // (120 × 150 + 80 × 600) × 10 = 660000 微元 = 0.66 元
        assertEquals(660_000L, record.getCostMicros());
        assertEquals("generate", record.getCallType());
        assertNull(record.getRequestContent(), "正文默认不落库");
        assertNull(record.getResponseContent(), "正文默认不落库");
    }

    @Test
    @DisplayName("生成没有专用路由：用默认提供商的默认模型")
    void generateFallsBackToDefaultProvider() {
        FakeGateway gateway = new FakeGateway(new ChatResult("生成的文案", "base-model", 1, 1));
        AiTextApplicationService service = service(gateway, new RecordingCallRecordRepository(),
                config(), null);

        AiTextResult result = service.generateText(
                TextGenerateCmd.create("写一段介绍", "智能手表", "medium", 0.7, 300));

        assertEquals("生成的文案", result.getContent());
        assertEquals("base-model", result.getModelName());
        assertEquals("base-model", gateway.lastRequest().model());
    }

    @Test
    @DisplayName("模型抛异常：异常照常抛给调用方，账本记一条失败")
    void failureIsRecordedAndRethrown() {
        FakeGateway gateway = new FakeGateway(new IllegalStateException("boom"));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(gateway, ledger, config(), null);

        assertThrows(IllegalStateException.class, () -> service.generateText(
                TextGenerateCmd.create("写一段介绍", null, null, null, null)));

        AiCallRecord record = ledger.single();
        assertFalse(record.isSuccess());
        assertEquals("IllegalStateException", record.getErrorCode());
        assertEquals(0, record.totalTokens());
        assertEquals(0L, record.getCostMicros());
    }

    @Test
    @DisplayName("记账失败不影响调用结果")
    void ledgerFailureDoesNotBreakCall() {
        FakeGateway gateway = new FakeGateway(new ChatResult("生成的文案", "base-model", 1, 1));
        AiCallRecordRepository brokenLedger = new AiCallRecordRepository() {
            @Override
            public void save(AiCallRecord record) {
                throw new IllegalStateException("db down");
            }

            @Override
            public void settle(String requestId, com.youyu.ai.domain.model.CallSettlement settlement) {
                throw new IllegalStateException("db down");
            }

            @Override
            public int failStaleRunning(long olderThanMs) {
                throw new IllegalStateException("db down");
            }

            @Override
            public int clearContent(java.util.List<String> requestIds) {
                throw new IllegalStateException("db down");
            }
        };
        AiTextApplicationService service = service(gateway, brokenLedger, config(), null);

        AiTextResult result = service.generateText(
                TextGenerateCmd.create("写一段介绍", null, null, null, null));

        assertEquals("生成的文案", result.getContent());
    }

    private AiTextApplicationService service(ChatGateway gateway, AiCallRecordRepository ledger,
                                             AiProviderConfig config, AiSceneRoute sceneRoute) {
        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require(any())).thenReturn(config);

        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        if (sceneRoute != null) {
            when(routes.find(sceneRoute.getSceneCode())).thenReturn(sceneRoute);
        }

        AiTextApplicationService service = new AiTextApplicationService();
        ReflectionTestUtils.setField(service, "providerCatalog", providers);
        ReflectionTestUtils.setField(service, "sceneRouteCatalog", routes);
        ReflectionTestUtils.setField(service, "chatGateway", gateway);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        return service;
    }

    private AiProviderConfig config() {
        return AiProviderConfig.restore("mock", "Mock", "https://example.com/v1", "base-model",
                "sk-1234567890", true, true, 30_000, 2, INPUT_PRICE_PER_1K, OUTPUT_PRICE_PER_1K, 1L);
    }

    private AiSceneRoute route(String scene, String provider, String model, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, provider, null, model, temperature, maxTokens, null, 1L);
    }

    /**
     * 假网关：记录最后一次请求，可配置抛异常。
     */
    private static final class FakeGateway implements ChatGateway {

        private final ChatResult result;
        private final RuntimeException failure;
        private ChatRequest lastRequest;

        private FakeGateway(ChatResult result) {
            this.result = result;
            this.failure = null;
        }

        private FakeGateway(RuntimeException failure) {
            this.result = null;
            this.failure = failure;
        }

        @Override
        public ChatResult chat(AiProviderConfig config, ChatRequest request) {
            this.lastRequest = request;
            if (failure != null) {
                throw failure;
            }
            return result;
        }

        @Override
        public void chatStream(AiProviderConfig config, ChatRequest request,
                               java.util.function.Consumer<com.youyu.ai.domain.model.StreamChunk> onChunk) {
            throw new UnsupportedOperationException("测试用例不涉及流式调用");
        }

        @Override
        public ChatResult ping(AiProviderConfig config) {
            throw new UnsupportedOperationException("测试用例不涉及连通性探测");
        }

        private ChatRequest lastRequest() {
            return lastRequest;
        }
    }
}
