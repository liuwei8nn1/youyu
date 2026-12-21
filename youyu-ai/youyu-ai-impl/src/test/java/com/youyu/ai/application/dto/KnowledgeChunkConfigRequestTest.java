package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.exception.ClientFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 修改切块参数请求校验：四项必填、id 必填、范围与相互关系。
 */
class KnowledgeChunkConfigRequestTest {

    @Test
    @DisplayName("四项切块参数必填：缺任意一项拒绝；四项合法通过")
    void requiresAllFourChunkFields() {
        KnowledgeChunkConfigRequest missing = base();
        missing.setMinChars(null);
        ClientFaultException ex = assertThrows(ClientFaultException.class, missing::validate);
        assertEquals(AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_REQUIRED, ex.getMessage());

        assertDoesNotThrow(base()::validate);
    }

    @Test
    @DisplayName("id 必填、单项越界与相互关系不合法均拒绝")
    void rejectsMissingIdOutOfRangeAndInvalidRelations() {
        KnowledgeChunkConfigRequest noId = base();
        noId.setId(null);
        ClientFaultException noIdEx = assertThrows(ClientFaultException.class, noId::validate);
        assertEquals(AiI18nKey.AI_KNOWLEDGE_DOC_ID_REQUIRED, noIdEx.getMessage());

        KnowledgeChunkConfigRequest range = base();
        range.setMaxChars(50);
        ClientFaultException rangeEx = assertThrows(ClientFaultException.class, range::validate);
        assertEquals(AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_INVALID, rangeEx.getMessage());

        KnowledgeChunkConfigRequest targetOverMax = base();
        targetOverMax.setTargetChars(600);
        targetOverMax.setMaxChars(500);
        ClientFaultException relationEx = assertThrows(ClientFaultException.class, targetOverMax::validate);
        assertEquals(AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID, relationEx.getMessage());
    }

    private static KnowledgeChunkConfigRequest base() {
        KnowledgeChunkConfigRequest request = new KnowledgeChunkConfigRequest();
        request.setId(1L);
        request.setTargetChars(400);
        request.setMaxChars(500);
        request.setOverlapChars(60);
        request.setMinChars(50);
        return request;
    }
}
