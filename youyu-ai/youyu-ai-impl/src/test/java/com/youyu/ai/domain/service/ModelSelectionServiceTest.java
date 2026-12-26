package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 模型选择规则：无默认厂商/默认模型；场景路由（场景 → DEFAULT）指定模型可用时优先，
 * 未配置或当前不可用则按排序取第一个启用 CHAT 模型（select + 排序）。
 */
class ModelSelectionServiceTest {

    private ModelCatalog modelCatalog;
    private ProviderCatalog providerCatalog;
    private SceneRouteCatalog sceneRouteCatalog;
    private ModelSelectionService service;

    @BeforeEach
    void setUp() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("ai.model.not.available", Locale.SIMPLIFIED_CHINESE, "所选模型不存在或已停用");
        messageSource.addMessage("ai.model.not.configured", Locale.SIMPLIFIED_CHINESE,
                "尚未配置可用的 AI 聊天模型（需启用模型且所属提供商已启用并配置密钥）");
        messageSource.addMessage("ai.provider.not.available", Locale.SIMPLIFIED_CHINESE, "AI 提供商不可用: {0}");
        I18N.messageSource = messageSource;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;

        modelCatalog = mock(ModelCatalog.class);
        providerCatalog = mock(ProviderCatalog.class);
        sceneRouteCatalog = mock(SceneRouteCatalog.class);
        service = new ModelSelectionService();
        ReflectionTestUtils.setField(service, "modelCatalog", modelCatalog);
        ReflectionTestUtils.setField(service, "providerCatalog", providerCatalog);
        ReflectionTestUtils.setField(service, "sceneRouteCatalog", sceneRouteCatalog);
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
        I18N.localeSupplier = Locale::getDefault;
    }

    @Test
    @DisplayName("场景路由指定模型：按模型 ID 解析，不接受路由里的任意模型字符串")
    void sceneRouteResolvesModelById() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(route("PRODUCT_QA", 11L));
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(null);
        when(modelCatalog.findEnabledChat(11L)).thenReturn(Optional.of(model(11L, 1L, "qwen-plus")));
        when(providerCatalog.requireById(1L)).thenReturn(provider(1L, "dashscope"));

        ModelSelectionService.ResolvedModel resolved = service.resolveScene(AiScene.PRODUCT_QA);

        assertEquals(11L, resolved.model().getId());
        assertEquals("dashscope", resolved.provider().getProviderCode());
    }

    @Test
    @DisplayName("场景未配置路由：走 DEFAULT 路由指定的模型")
    void missingSceneRouteFallsBackToDefaultRoute() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(null);
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(route("DEFAULT", 21L));
        when(modelCatalog.findEnabledChat(21L)).thenReturn(Optional.of(model(21L, 1L, "qwen-turbo")));
        when(providerCatalog.requireById(1L)).thenReturn(provider(1L, "dashscope"));

        ModelSelectionService.ResolvedModel resolved = service.resolveScene(AiScene.PRODUCT_QA);

        assertEquals(21L, resolved.model().getId());
    }

    @Test
    @DisplayName("路由模型已停用：不报错，按排序取下一个启用 CHAT 模型")
    void disabledRoutedModelFallsBackToFirstEnabled() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(route("PRODUCT_QA", 11L));
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(null);
        when(modelCatalog.findEnabledChat(11L)).thenReturn(Optional.empty());
        when(modelCatalog.listEnabledChat()).thenReturn(List.of(model(2L, 1L, "next-model")));
        when(providerCatalog.requireById(1L)).thenReturn(provider(1L, "dashscope"));

        ModelSelectionService.ResolvedModel resolved = service.resolveScene(AiScene.PRODUCT_QA);

        assertEquals(2L, resolved.model().getId());
    }

    @Test
    @DisplayName("路由模型的提供商不可用：不报错，按排序取下一个可用模型")
    void unavailableRoutedProviderFallsBackToFirstEnabled() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(route("PRODUCT_QA", 11L));
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(null);
        when(modelCatalog.findEnabledChat(11L)).thenReturn(Optional.of(model(11L, 2L, "route-model")));
        when(providerCatalog.requireById(2L)).thenThrow(BusinessFaultException.class);
        when(modelCatalog.listEnabledChat()).thenReturn(List.of(model(2L, 1L, "next-model")));
        when(providerCatalog.requireById(1L)).thenReturn(provider(1L, "dashscope"));

        ModelSelectionService.ResolvedModel resolved = service.resolveScene(AiScene.PRODUCT_QA);

        assertEquals(2L, resolved.model().getId());
    }

    @Test
    @DisplayName("没有任何路由：取排序第一且提供商可用的启用 CHAT 模型，跳过不可用提供商")
    void firstEnabledChatSkipsUnavailableProvider() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(null);
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(null);
        AiModelConfig bad = model(1L, 2L, "bad-model");
        AiModelConfig good = model(2L, 1L, "good-model");
        when(modelCatalog.listEnabledChat()).thenReturn(List.of(bad, good));
        when(providerCatalog.requireById(2L)).thenThrow(BusinessFaultException.class);
        when(providerCatalog.requireById(1L)).thenReturn(provider(1L, "dashscope"));

        ModelSelectionService.ResolvedModel resolved = service.resolveScene(AiScene.PRODUCT_QA);

        assertEquals(2L, resolved.model().getId());
        ChatTarget target = resolved.toTarget(0.3, 512);
        assertEquals(2L, target.modelId());
        assertEquals("good-model", target.model());
        assertEquals(0.3, target.temperature());
        assertEquals(512, target.maxTokens());
        assertEquals(150, target.inputPricePer1k());
        assertEquals(600, target.outputPricePer1k());
    }

    @Test
    @DisplayName("没有可用启用模型：报 AI_MODEL_NOT_CONFIGURED")
    void noEnabledModelThrowsNotConfigured() {
        when(sceneRouteCatalog.find("PRODUCT_QA")).thenReturn(null);
        when(sceneRouteCatalog.find("DEFAULT")).thenReturn(null);
        when(modelCatalog.listEnabledChat()).thenReturn(List.of());

        BusinessFaultException ex = assertThrows(BusinessFaultException.class,
                () -> service.resolveScene(AiScene.PRODUCT_QA));

        assertEquals("尚未配置可用的 AI 聊天模型（需启用模型且所属提供商已启用并配置密钥）", ex.getMessage());
    }

    @Test
    @DisplayName("显式指定模型不存在/停用/非 CHAT：报 AI_MODEL_NOT_AVAILABLE，不静默换模型")
    void explicitModelMustBeAvailableChat() {
        when(modelCatalog.findEnabledChat(99L)).thenReturn(Optional.empty());

        BusinessFaultException ex = assertThrows(BusinessFaultException.class,
                () -> service.requireEnabledChat(99L));

        assertEquals("所选模型不存在或已停用", ex.getMessage());
    }

    @Test
    @DisplayName("静默解析：模型停用或提供商不可用返回 empty（入口探测与可选模型列表用）")
    void findEnabledChatReturnsEmptyWhenUnavailable() {
        when(modelCatalog.findEnabledChat(12L)).thenReturn(Optional.of(model(12L, 2L, "backup-model")));
        when(providerCatalog.requireById(2L)).thenThrow(BusinessFaultException.class);

        assertTrue(service.findEnabledChat(null).isEmpty());
        assertTrue(service.findEnabledChat(99L).isEmpty());
        assertTrue(service.findEnabledChat(12L).isEmpty());
    }

    private AiSceneRoute route(String scene, Long modelId) {
        return AiSceneRoute.restore(scene, modelId, null, null, null, 1L);
    }

    private AiModelConfig model(Long id, Long providerId, String code) {
        AiModelConfig model = AiModelConfig.restore("CHAT", providerId, code, code, true,
                32_000, 20, 10, true, 1000, 6, 2, null, 150, 600, "", 1L, 0, 100, "{}");
        model.setId(id);
        return model;
    }

    private AiProviderConfig provider(Long id, String code) {
        AiProviderConfig provider = AiProviderConfig.create(code, code, "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}");
        provider.setId(id);
        return provider;
    }
}