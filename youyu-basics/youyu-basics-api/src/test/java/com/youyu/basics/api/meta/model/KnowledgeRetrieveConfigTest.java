package com.youyu.basics.api.meta.model;

import com.youyu.basics.api.constant.BasicsI18nKey;
import com.youyu.common.exception.ClientFaultException;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

public class KnowledgeRetrieveConfigTest {

    @Test
    public void defaultsAreValid() {
        KnowledgeRetrieveConfig config = new KnowledgeRetrieveConfig();
        config.validate();
        assertEquals(20, config.getVectorTopK().intValue());
        assertEquals(20, config.getLexicalTopK().intValue());
        assertEquals(8, config.getFusionTopK().intValue());
        assertEquals(0.35, config.getVectorMaxDistance(), 0.0001);
        assertEquals(3, config.getMaxPerDoc().intValue());
        assertEquals(3000, config.getMaxContextChars().intValue());
        assertNotNull(config.getStopwords());
        assertEquals(List.copyOf(KnowledgeRetrieveConfig.DEFAULT_STOPWORDS), config.getStopwords());
    }

    @Test
    public void rejectsInvalidValuesWithExpectedKeys() {
        KnowledgeRetrieveConfig config = new KnowledgeRetrieveConfig();
        config.setVectorTopK(51);
        assertInvalid(config, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_TOPK_INVALID);

        KnowledgeRetrieveConfig distance = new KnowledgeRetrieveConfig();
        distance.setVectorMaxDistance(2.1);
        assertInvalid(distance, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_DISTANCE_INVALID);

        KnowledgeRetrieveConfig perDoc = new KnowledgeRetrieveConfig();
        perDoc.setMaxPerDoc(0);
        assertInvalid(perDoc, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_MAX_PER_DOC_INVALID);

        KnowledgeRetrieveConfig context = new KnowledgeRetrieveConfig();
        context.setMaxContextChars(100);
        assertInvalid(context, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_CONTEXT_CHARS_INVALID);

        KnowledgeRetrieveConfig stopwords = new KnowledgeRetrieveConfig();
        stopwords.setStopwords(List.of("a".repeat(33)));
        assertInvalid(stopwords, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_STOPWORDS_INVALID);
    }

    @Test
    public void rejectsNullFields() {
        KnowledgeRetrieveConfig topK = new KnowledgeRetrieveConfig();
        topK.setVectorTopK(null);
        assertInvalid(topK, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_TOPK_INVALID);

        KnowledgeRetrieveConfig distance = new KnowledgeRetrieveConfig();
        distance.setVectorMaxDistance(null);
        assertInvalid(distance, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_DISTANCE_INVALID);

        KnowledgeRetrieveConfig perDoc = new KnowledgeRetrieveConfig();
        perDoc.setMaxPerDoc(null);
        assertInvalid(perDoc, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_MAX_PER_DOC_INVALID);

        KnowledgeRetrieveConfig context = new KnowledgeRetrieveConfig();
        context.setMaxContextChars(null);
        assertInvalid(context, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_CONTEXT_CHARS_INVALID);

        KnowledgeRetrieveConfig stopwords = new KnowledgeRetrieveConfig();
        stopwords.setStopwords(null);
        assertInvalid(stopwords, BasicsI18nKey.META_TYPE_AI_KNOWLEDGE_RETRIEVE_STOPWORDS_INVALID);
    }

    private static void assertInvalid(KnowledgeRetrieveConfig config, String expectedKey) {
        try {
            config.validate();
            fail("expected ClientFaultException");
        } catch (ClientFaultException e) {
            assertEquals(expectedKey, e.getMessage());
        }
    }
}
