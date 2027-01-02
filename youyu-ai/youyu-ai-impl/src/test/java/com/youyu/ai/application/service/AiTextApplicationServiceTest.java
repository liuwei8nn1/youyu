package com.youyu.ai.application.service;

import com.youyu.ai.api.dto.AiGenerateRequest;
import com.youyu.ai.api.dto.AiPolishRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.SceneRouteTarget;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.service.ModelSelectionService;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.ai.support.MockChatModel;
import com.youyu.ai.support.RecordingCallRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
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
 * 一次性文本用例（不联网）：场景路由 → 提供商目录 → ChatClient → 账本。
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
        MockChatModel model = new MockChatModel("润色后的文案", 12, 8);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(model, ledger, config(),
                route("PRODUCT_DESC", 7L, 0.2, 256));

        AiTextResult result = service.polishText(polishRequest("原文本", "marketing"));

        assertEquals("润色后的文案", result.getContent());
        assertEquals("override-model", result.getModelName());

        ChatOptions options = model.getLastPrompt().getOptions();
        assertEquals("override-model", options.getModel());
        assertEquals(0.2, options.getTemperature());
        assertEquals(256, options.getMaxTokens());
        assertTrue(model.getLastPrompt().getInstructions().get(0).getText().contains("营销推广风格"),
                "风格要求要进提示词");

        AiCallRecord record = ledger.single();
        assertEquals("PRODUCT_DESC", record.getSceneCode());
        assertEquals("mock", record.getProviderCode());
        assertEquals("polish", record.getCallType());
        assertEquals("override-model", record.getModel());
        assertTrue(record.isSuccess());
    }

    @Test
    @DisplayName("润色方向是可选的：填了原样进提示词，不填不出现")
    void polishHintIsOptional() {
        MockChatModel withHint = new MockChatModel("润色后的文案", 1, 1);
        AiTextApplicationService service = service(withHint, new RecordingCallRecordRepository(), config(), null);
        AiPolishRequest request = polishRequest("原文本", null);
        request.setHint("突出性价比，面向年轻用户");
        service.polishText(request);
        assertTrue(withHint.getLastPrompt().getInstructions().get(0).getText().contains("润色要求: 突出性价比，面向年轻用户"),
                "hint 要原样进提示词");

        MockChatModel withoutHint = new MockChatModel("润色后的文案", 1, 1);
        AiTextApplicationService service2 = service(withoutHint, new RecordingCallRecordRepository(), config(), null);
        service2.polishText(polishRequest("原文本", null));
        assertFalse(withoutHint.getLastPrompt().getInstructions().get(0).getText().contains("润色要求:"),
                "hint 为空时提示词里不出现该段");
    }

    @Test
    @DisplayName("token 取 usage，成本按单价整数计算")
    void tokensAndCostComeFromUsage() {
        MockChatModel model = new MockChatModel("生成的文案", 120, 80);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(model, ledger, config(), null);

        AiTextResult result = service.generateText(generateRequest("写一段介绍", 0.7, 300));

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
    @DisplayName("生成没有专用路由：取排序第一的启用 CHAT 模型，请求级参数优先")
    void generateFallsBackToFirstEnabledModel() {
        MockChatModel model = new MockChatModel("生成的文案", 1, 1);
        AiTextApplicationService service = service(model, new RecordingCallRecordRepository(), config(), null);

        AiTextResult result = service.generateText(generateRequest("写一段介绍", 0.7, 300));

        assertEquals("生成的文案", result.getContent());
        assertEquals("base-model", result.getModelName());
        ChatOptions options = model.getLastPrompt().getOptions();
        assertEquals("base-model", options.getModel());
        assertEquals(0.7, options.getTemperature());
        assertEquals(300, options.getMaxTokens());
    }

    @Test
    @DisplayName("温度留空：请求与场景路由均未配置时不下发 temperature")
    void temperatureOmittedWhenRequestAndRouteBothNull() {
        MockChatModel model = new MockChatModel("生成的文案", 1, 1);
        AiTextApplicationService service = service(model, new RecordingCallRecordRepository(), config(), null);

        service.generateText(generateRequest("写一段介绍", null, null));

        ChatOptions options = model.getLastPrompt().getOptions();
        assertEquals("base-model", options.getModel());
        assertNull(options.getTemperature());
    }

    @Test
    @DisplayName("模型抛异常：异常照常抛给调用方，账本记一条失败")
    void failureIsRecordedAndRethrown() {
        MockChatModel model = MockChatModel.failing(new IllegalStateException("boom"));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        AiTextApplicationService service = service(model, ledger, config(), null);

        assertThrows(IllegalStateException.class,
                () -> service.generateText(generateRequest("写一段介绍", null, null)));

        AiCallRecord record = ledger.single();
        assertFalse(record.isSuccess());
        assertEquals("IllegalStateException", record.getErrorCode());
        assertEquals(0, record.totalTokens());
        assertEquals(0L, record.getCostMicros());
    }

    @Test
    @DisplayName("记账失败不影响调用结果")
    void ledgerFailureDoesNotBreakCall() {
        MockChatModel model = new MockChatModel("生成的文案", 1, 1);
        AiCallRecordRepository brokenLedger = new AiCallRecordRepository() {
            @Override
            public void save(AiCallRecord record) {
                throw new IllegalStateException("db down");
            }

            @Override
            public long saveRunning(AiCallRecord record) {
                throw new IllegalStateException("db down");
            }

            @Override
            public void settle(Long id, com.youyu.ai.domain.model.CallSettlement settlement) {
                throw new IllegalStateException("db down");
            }

            @Override
            public int failStaleRunning(long olderThanMs) {
                throw new IllegalStateException("db down");
            }

            @Override
            public int clearContentByConversation(Long conversationId) {
                throw new IllegalStateException("db down");
            }
        };
        AiTextApplicationService service = service(model, brokenLedger, config(), null);

        AiTextResult result = service.generateText(generateRequest("写一段介绍", null, null));

        assertEquals("生成的文案", result.getContent());
    }

    private AiTextApplicationService service(MockChatModel model, AiCallRecordRepository ledger,
                                             AiProviderConfig config, AiSceneRoute sceneRoute) {
        AiModelConfig baseModel = AiModelConfig.create(AiModelConfig.TYPE_CHAT, 1L, "base-model", "基础模型",
                true, 32000, 20, 10, true, 1000, 6, 2, null,
                INPUT_PRICE_PER_1K, OUTPUT_PRICE_PER_1K, null, 0, 100, "{}");
        baseModel.setId(1L);
        baseModel.attachProviderCode("mock");
        AiModelConfig routedModel = AiModelConfig.create(AiModelConfig.TYPE_CHAT, 1L, "override-model", "覆盖模型",
                true, 32000, 20, 10, true, 1000, 6, 2, null,
                INPUT_PRICE_PER_1K, OUTPUT_PRICE_PER_1K, null, 0, 100, "{}");
        routedModel.setId(7L);
        routedModel.attachProviderCode("mock");

        ModelSelectionService selection = mock(ModelSelectionService.class);
        when(selection.resolveRoute(any())).thenAnswer(inv -> sceneRoute == null
                ? SceneRouteTarget.empty()
                : new SceneRouteTarget(sceneRoute.getModelId(),
                sceneRoute.getTemperature(), sceneRoute.getMaxTokens()));
        when(selection.resolveScene(any())).thenAnswer(inv -> {
            boolean override = sceneRoute != null && Long.valueOf(7L).equals(sceneRoute.getModelId());
            return new ModelSelectionService.ResolvedModel(override ? routedModel : baseModel, config);
        });

        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenReturn(ChatClient.create(model));

        AiTextApplicationService service = new AiTextApplicationService();
        ReflectionTestUtils.setField(service, "modelSelectionService", selection);
        ReflectionTestUtils.setField(service, "chatClientRegistry", registry);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        return service;
    }

    private AiPolishRequest polishRequest(String originalText, String style) {
        AiPolishRequest request = new AiPolishRequest();
        request.setOriginalText(originalText);
        request.setStyle(style);
        request.setTargetLanguage("zh");
        request.setMaxLength(100);
        return request;
    }

    private AiGenerateRequest generateRequest(String prompt, Double temperature, Integer maxTokens) {
        AiGenerateRequest request = new AiGenerateRequest();
        request.setPrompt(prompt);
        request.setTopic("智能手表");
        request.setLength("medium");
        request.setTemperature(temperature);
        request.setMaxTokens(maxTokens);
        return request;
    }

    private AiProviderConfig config() {
        AiProviderConfig config = AiProviderConfig.create("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}");
        config.setId(1L);
        return config;
    }

    private AiSceneRoute route(String scene, Long modelId, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, modelId, temperature, maxTokens, null, 1L);
    }
}
