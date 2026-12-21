package com.youyu.ai.application.dto;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.common.exception.ClientFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 上传登记入参校验：切块参数范围、关系与 maxTokens 互斥（信任边界只校验一次）。
 */
class KnowledgeUploadRequestTest {

    @Test
    @DisplayName("默认值与边界：maxTokens 2000 换算上限 4000 / 目标夹到 2000；仅传 maxChars 2501~4000 合法")
    void acceptsBoundaryCombinations() {
        assertDoesNotThrow(base()::validate);

        KnowledgeUploadRequest maxTokensUpper = base();
        maxTokensUpper.setMaxTokens(2000);
        assertDoesNotThrow(maxTokensUpper::validate);

        KnowledgeUploadRequest onlyMaxUpper = base();
        onlyMaxUpper.setMaxChars(2501);
        assertDoesNotThrow(onlyMaxUpper::validate);

        KnowledgeUploadRequest maxUpper = base();
        maxUpper.setMaxChars(4000);
        assertDoesNotThrow(maxUpper::validate);
    }

    @Test
    @DisplayName("关系校验：目标大于上限、重叠不小于目标、末片最小大于目标均拒绝")
    void rejectsInvalidRelations() {
        KnowledgeUploadRequest targetOverMax = base();
        targetOverMax.setTargetChars(600);
        targetOverMax.setMaxChars(500);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID, targetOverMax);

        KnowledgeUploadRequest overlapNotLessThanTarget = base();
        overlapNotLessThanTarget.setTargetChars(200);
        overlapNotLessThanTarget.setMaxChars(300);
        overlapNotLessThanTarget.setOverlapChars(200);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID, overlapNotLessThanTarget);

        KnowledgeUploadRequest minOverTarget = base();
        minOverTarget.setTargetChars(100);
        minOverTarget.setMaxChars(200);
        minOverTarget.setMinChars(120);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_CONFIG_INVALID, minOverTarget);
    }

    @Test
    @DisplayName("maxTokens 与显式 targetChars / maxChars 互斥；单项越界按对应字段拒绝")
    void rejectsConflictAndOutOfRange() {
        KnowledgeUploadRequest conflict = base();
        conflict.setMaxTokens(300);
        conflict.setMaxChars(600);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_TOKENS_CONFLICT, conflict);

        KnowledgeUploadRequest tokensLow = base();
        tokensLow.setMaxTokens(49);
        assertFault(AiI18nKey.AI_KNOWLEDGE_MAX_TOKENS_INVALID, tokensLow);

        KnowledgeUploadRequest targetHigh = base();
        targetHigh.setTargetChars(2001);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_TARGET_INVALID, targetHigh);

        KnowledgeUploadRequest maxHigh = base();
        maxHigh.setMaxChars(4001);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_MAX_INVALID, maxHigh);

        KnowledgeUploadRequest overlapHigh = base();
        overlapHigh.setOverlapChars(501);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_OVERLAP_INVALID, overlapHigh);

        KnowledgeUploadRequest minHigh = base();
        minHigh.setMinChars(501);
        assertFault(AiI18nKey.AI_KNOWLEDGE_CHUNK_MIN_INVALID, minHigh);
    }

    private static KnowledgeUploadRequest base() {
        KnowledgeUploadRequest request = new KnowledgeUploadRequest();
        request.setTitle("退货政策");
        request.setFileId("file-1");
        return request;
    }

    private static void assertFault(String expectedKey, KnowledgeUploadRequest request) {
        ClientFaultException ex = assertThrows(ClientFaultException.class, request::validate);
        assertEquals(expectedKey, ex.getMessage());
    }
}
