package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.exception.ClientFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 模型配置入参校验：EMBEDDING 类型只接受 1024 维与合法单价，CHAT 校验上下文 / 摘要参数。
 */
class AiModelSaveRequestTest {

    @Test
    @DisplayName("EMBEDDING：1024 维 + 合法单价通过；维度非 1024 或单价越界拒绝")
    void embeddingValidation() {
        AiModelSaveRequest request = base();
        request.setModelType("embedding");
        request.setEmbeddingDimension(1024);
        request.setInputPricePer1k(10);
        request.setOutputPricePer1k(0);
        request.validate();

        request.setEmbeddingDimension(768);
        assertFault(AiI18nKey.AI_MODEL_EMBEDDING_DIMENSION_INVALID, request);

        request.setEmbeddingDimension(1024);
        request.setInputPricePer1k(-1);
        assertFault(AiI18nKey.AI_MODEL_EMBEDDING_PRICE_INVALID, request);

        request.setInputPricePer1k(1_000_001);
        assertFault(AiI18nKey.AI_MODEL_EMBEDDING_PRICE_INVALID, request);

        request.setInputPricePer1k(10);
        request.setOutputPricePer1k(5);
        assertFault(AiI18nKey.AI_MODEL_PRICE_INVALID, request);
    }

    @Test
    @DisplayName("modelType：空默认 CHAT；非法类型拒绝")
    void modelTypeValidation() {
        AiModelSaveRequest request = base();
        request.setModelType(null);
        request.setContextWindowTokens(32000);
        request.validate();

        request.setModelType("VISION");
        assertFault(AiI18nKey.AI_MODEL_TYPE_INVALID, request);
    }

    @Test
    @DisplayName("CHAT：上下文窗口 / 摘要参数越界按字段拒绝，EMBEDDING 字段不参与 CHAT 校验")
    void chatValidation() {
        AiModelSaveRequest request = base();
        request.setContextWindowTokens(512);
        assertFault(AiI18nKey.AI_MODEL_CONTEXT_WINDOW_INVALID, request);

        request.setContextWindowTokens(32000);
        request.setSummaryKeepMessages(0);
        assertFault(AiI18nKey.AI_MODEL_SUMMARY_KEEP_INVALID, request);

        request.setSummaryKeepMessages(6);
        request.setEmbeddingDimension(768);
        request.validate();

        request.setInputPricePer1k(-1);
        assertFault(AiI18nKey.AI_MODEL_PRICE_INVALID, request);

        request.setInputPricePer1k(10);
        request.setOutputPricePer1k(1_000_001);
        assertFault(AiI18nKey.AI_MODEL_PRICE_INVALID, request);

        request.setInputPricePer1k(null);
        request.setOutputPricePer1k(1_000_001);
        assertFault(AiI18nKey.AI_MODEL_PRICE_INVALID, request);
    }

    private static AiModelSaveRequest base() {
        AiModelSaveRequest request = new AiModelSaveRequest();
        request.setProviderId(1L);
        request.setModelCode("text-embedding-v3");
        request.setDisplayName("向量模型");
        return request;
    }

    private static void assertFault(String expectedKey, AiModelSaveRequest request) {
        ClientFaultException ex = assertThrows(ClientFaultException.class, request::validate);
        assertEquals(expectedKey, ex.getMessage());
    }
}
