package com.youyu.ai.infrastructure.external.adapter;

import com.youyu.ai.domain.command.TextGenerateCmd;
import com.youyu.ai.domain.command.TextPolishCmd;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.repository.AiSceneRouteRepository;
import com.youyu.ai.infrastructure.external.chat.ChatClientFactory;
import com.youyu.ai.infrastructure.external.registry.ProviderRegistry;
import com.youyu.ai.infrastructure.external.registry.SceneRouter;
import com.youyu.ai.support.MockChatModel;
import com.youyu.ai.support.RecordingCallRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 端到端（不联网）：场景路由 → 注册表 → MockChatModel → 账本。
 * <p>
 * 两个重点：① 模型/提供商/参数确实来自 DB 配置；② token 与成本取模型返回的 usage，
 * 而不是按字符数估算。
 */
class AiTextServiceImplTest {

    private static final int INPUT_PRICE_PER_1K = 150;
    private static final int OUTPUT_PRICE_PER_1K = 600;

    @Test
    @DisplayName("润色走 PRODUCT_DESC 路由并应用模型覆盖")
    void polishUsesSceneRouteAndModelOverride() {
        MockChatModel model = new MockChatModel("润色后的文案");
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextServiceImpl service = service(model, ledger::save,
                List.of(config("mock", "sk-1234567890", "base-model")),
                List.of(AiSceneRoute.restore("PRODUCT_DESC", "mock", null, "override-model", 0.2, 256, null, 1L)));

        AiTextResult result = service.polishText(
                TextPolishCmd.create("原文本", "marketing", "zh", 100));

        assertEquals("润色后的文案", result.getContent());
        assertEquals("override-model", result.getModelName());
        assertEquals("override-model", model.getLastPrompt().getOptions().getModel());
        assertEquals(0.2, model.getLastPrompt().getOptions().getTemperature());
        assertEquals(256, model.getLastPrompt().getOptions().getMaxTokens());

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
        MockChatModel model = new MockChatModel("生成的文案", 120, 80);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextServiceImpl service = service(model, ledger::save,
                List.of(config("mock", "sk-1234567890", "base-model")),
                List.of());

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
    @DisplayName("生成没有专用路由：用默认 provider 的默认模型")
    void generateFallsBackToDefaultProvider() {
        MockChatModel model = new MockChatModel("生成的文案");
        AiTextServiceImpl service = service(model, new RecordingCallRecordRepository()::save,
                List.of(config("mock", "sk-1234567890", "base-model")),
                List.of());

        AiTextResult result = service.generateText(
                TextGenerateCmd.create("写一段介绍", "智能手表", "medium", 0.7, 300));

        assertEquals("生成的文案", result.getContent());
        assertEquals("base-model", result.getModelName());
        // 没有覆盖时不下发 options：模型名由构建 ChatModel 时写入的默认值生效
        assertNull(model.getLastPrompt().getOptions().getModel());
    }

    @Test
    @DisplayName("模型抛异常：异常照常抛给调用方，账本记一条失败")
    void failureIsRecordedAndRethrown() {
        MockChatModel model = MockChatModel.failing(new IllegalStateException("boom"));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextServiceImpl service = service(model, ledger::save,
                List.of(config("mock", "sk-1234567890", "base-model")),
                List.of());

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
        MockChatModel model = new MockChatModel("生成的文案");
        AiCallRecordRepository brokenLedger = record -> {
            throw new IllegalStateException("db down");
        };
        AiTextServiceImpl service = service(model, brokenLedger,
                List.of(config("mock", "sk-1234567890", "base-model")), List.of());

        AiTextResult result = service.generateText(
                TextGenerateCmd.create("写一段介绍", null, null, null, null));

        assertEquals("生成的文案", result.getContent());
    }

    private AiTextServiceImpl service(MockChatModel model, AiCallRecordRepository ledger,
                                      List<AiProviderConfig> configs, List<AiSceneRoute> routes) {
        ProviderRegistry registry = new ProviderRegistry();
        AiProviderConfigRepository providerRepository = mock(AiProviderConfigRepository.class);
        when(providerRepository.findEnabled()).thenReturn(configs);
        ReflectionTestUtils.setField(registry, "repository", providerRepository);
        ReflectionTestUtils.setField(registry, "chatClientFactory",
                (ChatClientFactory) config -> ChatClient.create(model));
        registry.refresh();

        SceneRouter router = new SceneRouter();
        AiSceneRouteRepository routeRepository = mock(AiSceneRouteRepository.class);
        when(routeRepository.findAllRoutes()).thenReturn(routes);
        ReflectionTestUtils.setField(router, "repository", routeRepository);
        router.refresh();

        AiTextServiceImpl service = new AiTextServiceImpl();
        ReflectionTestUtils.setField(service, "providerRegistry", registry);
        ReflectionTestUtils.setField(service, "sceneRouter", router);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        return service;
    }

    private AiProviderConfig config(String code, String apiKey, String model) {
        return AiProviderConfig.restore(code, code, "https://example.com/v1", model, apiKey,
                true, true, 30_000, 2, INPUT_PRICE_PER_1K, OUTPUT_PRICE_PER_1K, 1L);
    }
}
