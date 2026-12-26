package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.I18N;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 提供商目录语义：表空可启动、按编码/主键取可用提供商、无默认标记、无 key/停用不进快照、refresh 后重新回源。
 */
class ProviderCatalogTest {

    @BeforeEach
    void setUp() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("ai.not.configured", Locale.SIMPLIFIED_CHINESE, "AI 尚未配置");
        messageSource.addMessage("ai.provider.not.available", Locale.SIMPLIFIED_CHINESE, "提供商不可用: {0}");
        I18N.messageSource = messageSource;
        I18N.localeSupplier = () -> Locale.SIMPLIFIED_CHINESE;
    }

    @AfterEach
    void tearDown() {
        I18N.messageSource = null;
        I18N.localeSupplier = Locale::getDefault;
    }

    @Test
    @DisplayName("表空：可启动，取配置报 AI_NOT_CONFIGURED")
    void emptyTableIsNotConfigured() {
        ProviderCatalog catalog = newCatalog(List.of());

        assertTrue(catalog.availableCodes().isEmpty());
        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> catalog.require(null));
        // AssertBusiness 统一走 BusinessFaultException 单参构造，业务码固定 "400001"（与参数错误的 400 区分）
        assertEquals(GenericErrorCode.BUSINESS_FAILED.code(), ex.spec().code());
        assertEquals("AI 尚未配置", ex.getMessage());
    }

    @Test
    @DisplayName("按编码与主键取启用的提供商")
    void requiresByCodeAndId() {
        ProviderCatalog catalog = newCatalog(List.of(config(1L, "mock", "sk-1234567890", true)));

        assertEquals(List.of("mock"), catalog.availableCodes());
        assertEquals("mock", catalog.require("mock").getProviderCode());
        assertEquals("mock", catalog.requireById(1L).getProviderCode());
    }

    @Test
    @DisplayName("多个启用提供商互不干扰，不再猜默认提供商")
    void multipleProvidersResolveIndependently() {
        ProviderCatalog catalog = newCatalog(List.of(
                config(1L, "a", "sk-aaaaaaaaaa", true),
                config(2L, "b", "sk-bbbbbbbbbb", true)));

        assertEquals(2, catalog.availableCodes().size());
        assertEquals("a", catalog.require("a").getProviderCode());
        assertEquals("b", catalog.requireById(2L).getProviderCode());
        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> catalog.require(null));
        assertEquals("提供商不可用: null", ex.getMessage());
    }

    @Test
    @DisplayName("停用或无 key 的 provider 不进快照")
    void unusableProvidersAreSkipped() {
        ProviderCatalog catalog = newCatalog(List.of(
                config(1L, "disabled", "sk-1234567890", false),
                config(2L, "no-key", "  ", true)));

        assertTrue(catalog.availableCodes().isEmpty());
        assertThrows(BusinessFaultException.class, () -> catalog.require("disabled"));
    }

    @Test
    @DisplayName("显式指定不存在的 provider：报明确异常而不是回落到其他提供商")
    void unknownProviderIsRejected() {
        ProviderCatalog catalog = newCatalog(List.of(config(1L, "mock", "sk-1234567890", true)));

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> catalog.require("nope"));
        // 文案在抛出时渲染：key 命中 + {0} 已替换
        assertEquals("提供商不可用: nope", ex.getMessage());
    }

    @Test
    @DisplayName("refresh 后重新回源，旧快照不再被使用")
    void refreshReloadsFromRepository() {
        List<AiProviderConfig> configs = new ArrayList<>(
                List.of(config(1L, "old", "sk-1234567890", true)));
        ProviderCatalog catalog = newCatalog(configs);
        assertEquals("old", catalog.require("old").getProviderCode());

        configs.set(0, config(1L, "new", "sk-1234567890", true));
        catalog.refresh();

        assertEquals("new", catalog.require("new").getProviderCode());
    }

    private ProviderCatalog newCatalog(List<AiProviderConfig> configs) {
        ProviderCatalog catalog = new ProviderCatalog();
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findEnabled()).thenAnswer(invocation -> configs);
        ReflectionTestUtils.setField(catalog, "repository", repository);
        return catalog;
    }

    private AiProviderConfig config(Long id, String code, String apiKey, boolean enabled) {
        AiProviderConfig config = AiProviderConfig.create(code, code, "https://example.com/v1", apiKey,
                enabled, 30_000, 2, "CUSTOM", 0, "{}");
        config.setId(id);
        return config;
    }
}