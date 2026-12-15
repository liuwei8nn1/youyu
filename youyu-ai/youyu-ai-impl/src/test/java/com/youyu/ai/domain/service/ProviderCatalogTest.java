package com.youyu.ai.domain.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.repository.AiProviderConfigRepository;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.youyu.ai.api.constant.AiI18nKey;

/**
 * 提供商目录语义：表空可启动、默认 provider 唯一、无 key/停用不进快照、refresh 后重新回源。
 */
class ProviderCatalogTest {

    @BeforeEach
    void setUp() {
        StaticMessageSource messageSource = new StaticMessageSource();
        messageSource.addMessage("ai.not.configured", Locale.SIMPLIFIED_CHINESE, "AI 尚未配置");
        messageSource.addMessage("ai.provider.not.available", Locale.SIMPLIFIED_CHINESE, "提供商不可用: {0}");
        messageSource.addMessage("ai.default.provider.ambiguous", Locale.SIMPLIFIED_CHINESE, "默认不唯一");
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
        assertEquals(AiI18nKey.AI_NOT_CONFIGURED, ex.msgKey());
    }

    @Test
    @DisplayName("只启用一个且没标默认：它就是默认")
    void singleProviderBecomesDefault() {
        ProviderCatalog catalog = newCatalog(List.of(config("mock", "sk-1234567890", true, false)));

        assertEquals(List.of("mock"), catalog.availableCodes());
        assertEquals("mock", catalog.require(null).getProviderCode());
        assertEquals("mock", catalog.require("mock").getProviderCode());
    }

    @Test
    @DisplayName("多个启用但没标默认：不猜第一个，直接报配置错误")
    void multipleWithoutDefaultIsAmbiguous() {
        ProviderCatalog catalog = newCatalog(List.of(
                config("a", "sk-aaaaaaaaaa", true, false),
                config("b", "sk-bbbbbbbbbb", true, false)));

        assertEquals(2, catalog.availableCodes().size());
        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> catalog.require(null));
        assertEquals(AiI18nKey.AI_DEFAULT_PROVIDER_AMBIGUOUS, ex.msgKey());
    }

    @Test
    @DisplayName("停用或无 key 的 provider 不进快照")
    void unusableProvidersAreSkipped() {
        ProviderCatalog catalog = newCatalog(List.of(
                config("disabled", "sk-1234567890", false, true),
                config("no-key", "  ", true, true)));

        assertTrue(catalog.availableCodes().isEmpty());
        assertThrows(BusinessFaultException.class, () -> catalog.require("disabled"));
    }

    @Test
    @DisplayName("显式指定不存在的 provider：报明确异常而不是回落到默认")
    void unknownProviderIsRejected() {
        ProviderCatalog catalog = newCatalog(List.of(config("mock", "sk-1234567890", true, true)));

        BusinessFaultException ex = assertThrows(BusinessFaultException.class, () -> catalog.require("nope"));
        // StaticMessageSource 不做 {0} 替换，这里只校验文案命中与异常类型
        assertEquals(AiI18nKey.AI_PROVIDER_NOT_AVAILABLE, ex.msgKey());
    }

    @Test
    @DisplayName("refresh 后重新回源，旧快照不再被使用")
    void refreshReloadsFromRepository() {
        List<AiProviderConfig> configs = new java.util.ArrayList<>(
                List.of(config("old", "sk-1234567890", true, true)));
        ProviderCatalog catalog = newCatalog(configs);
        assertEquals("old", catalog.require(null).getProviderCode());

        configs.set(0, config("new", "sk-1234567890", true, true));
        catalog.refresh();

        assertEquals("new", catalog.require(null).getProviderCode());
    }

    private ProviderCatalog newCatalog(List<AiProviderConfig> configs) {
        ProviderCatalog catalog = new ProviderCatalog();
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findEnabled()).thenAnswer(invocation -> configs);
        ReflectionTestUtils.setField(catalog, "repository", repository);
        return catalog;
    }

    private AiProviderConfig config(String code, String apiKey, boolean enabled, boolean isDefault) {
        return AiProviderConfig.restore(code, code, "https://example.com/v1", "model-" + code, apiKey,
                enabled, isDefault, 30_000, 2, 0, 0, 1L);
    }
}
