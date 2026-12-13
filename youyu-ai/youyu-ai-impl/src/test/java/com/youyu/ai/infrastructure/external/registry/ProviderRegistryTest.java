package com.youyu.ai.infrastructure.external.registry;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.ai.infrastructure.external.chat.ChatClientFactory;
import com.youyu.ai.support.MockChatModel;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 注册表核心语义：表空可启动、默认 provider 唯一、按 config_version 增量重建、无 key 不进表。
 */
class ProviderRegistryTest {

    private StaticMessageSource messageSource;

    @BeforeEach
    void setUp() {
        messageSource = new StaticMessageSource();
        messageSource.addMessage("ai.not.configured", java.util.Locale.SIMPLIFIED_CHINESE, "AI 尚未配置");
        messageSource.addMessage("ai.provider.not.available", java.util.Locale.SIMPLIFIED_CHINESE, "提供商不可用: {0}");
        messageSource.addMessage("ai.default.provider.ambiguous", java.util.Locale.SIMPLIFIED_CHINESE, "默认不唯一");
        I18N.messageSource = messageSource;
        I18N.localeSupplier = () -> java.util.Locale.SIMPLIFIED_CHINESE;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
        I18N.localeSupplier = java.util.Locale::getDefault;
    }

    @Test
    @DisplayName("表空：刷新不抛异常，取客户端报 AI_NOT_CONFIGURED")
    void emptyTableIsNotConfigured() {
        ProviderRegistry registry = newRegistry(List.of(), new AtomicInteger());

        registry.refresh();

        assertTrue(registry.availableCodes().isEmpty());
        DomainException ex = assertThrows(DomainException.class, () -> registry.client(null));
        assertEquals(Result.BUSINESS_ERROR, ex.getCode());
        assertTrue(ex.getMessage().contains("尚未配置"), ex.getMessage());
    }

    @Test
    @DisplayName("只启用一个且没标默认：它就是默认")
    void singleProviderBecomesDefault() {
        ProviderRegistry registry = newRegistry(List.of(config("mock", "sk-1234567890", true, false, 1)),
                new AtomicInteger());

        registry.refresh();

        assertEquals(List.of("mock"), registry.availableCodes());
        assertEquals("mock", registry.defaultProviderCode());
        assertEquals("mock", registry.client(null).providerCode());
    }

    @Test
    @DisplayName("多个启用但没标默认：不猜第一个，直接报配置错误")
    void multipleWithoutDefaultIsAmbiguous() {
        ProviderRegistry registry = newRegistry(List.of(
                config("a", "sk-aaaaaaaaaa", true, false, 1),
                config("b", "sk-bbbbbbbbbb", true, false, 1)), new AtomicInteger());

        registry.refresh();

        assertEquals(2, registry.availableCodes().size());
        assertNull(registry.defaultProviderCode());
        DomainException ex = assertThrows(DomainException.class, () -> registry.client(null));
        assertTrue(ex.getMessage().contains("默认不唯一"), ex.getMessage());
    }

    @Test
    @DisplayName("停用或无 key 的 provider 不进注册表")
    void unusableProvidersAreSkipped() {
        ProviderRegistry registry = newRegistry(List.of(
                config("disabled", "sk-1234567890", false, true, 1),
                config("no-key", "  ", true, true, 1)), new AtomicInteger());

        registry.refresh();

        assertTrue(registry.availableCodes().isEmpty());
        assertThrows(DomainException.class, () -> registry.client("disabled"));
    }

    @Test
    @DisplayName("显式指定不存在的 provider：报明确异常而不是回落到默认")
    void unknownProviderIsRejected() {
        ProviderRegistry registry = newRegistry(List.of(config("mock", "sk-1234567890", true, true, 1)),
                new AtomicInteger());

        registry.refresh();

        DomainException ex = assertThrows(DomainException.class, () -> registry.client("nope"));
        // StaticMessageSource 不做 {0} 替换，这里只校验文案命中与异常类型，参数透传由 I18N.msg 保证
        assertTrue(ex.getMessage().contains("提供商不可用"), ex.getMessage());
    }

    @Test
    @DisplayName("config_version 不变不重建，变更才重建")
    void rebuildsOnlyWhenVersionChanges() {
        AtomicInteger builds = new AtomicInteger();
        List<AiProviderConfig> configs = new ArrayList<>(List.of(config("mock", "sk-1234567890", true, true, 1)));
        ProviderRegistry registry = newRegistry(configs, builds);

        registry.refresh();
        registry.refresh();
        assertEquals(1, builds.get(), "版本未变化时不应重建客户端");

        configs.set(0, config("mock", "sk-1234567890", true, true, 2));
        registry.refresh();
        assertEquals(2, builds.get(), "config_version 变化后必须重建");
    }

    private ProviderRegistry newRegistry(List<AiProviderConfig> configs, AtomicInteger builds) {
        ProviderRegistry registry = new ProviderRegistry();
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findEnabled()).thenAnswer(invocation -> configs);
        ChatClientFactory factory = config -> {
            builds.incrementAndGet();
            return ChatClient.create(new MockChatModel("ok:" + config.getProviderCode()));
        };
        ReflectionTestUtils.setField(registry, "repository", repository);
        ReflectionTestUtils.setField(registry, "chatClientFactory", factory);
        return registry;
    }

    private AiProviderConfig config(String code, String apiKey, boolean enabled, boolean isDefault, long version) {
        return AiProviderConfig.restore(code, code, "https://example.com/v1", "model-" + code, apiKey,
                enabled, isDefault, 30_000, 2, 0, 0, version);
    }
}
