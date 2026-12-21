package com.youyu.ai.interfaces.converter;

import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.common.i18n.I18N;

/**
 * 知识库视图转换用到的派生字段辅助（放在 Mapper 之外，避免 MapStruct 把 String→String 方法当成通用字段转换器）。
 */
final class KnowledgeVoSupport {

    static final int RAW_TEXT_PREVIEW_CHARS = 2000;
    static final int CHUNK_PREVIEW_CHARS = 300;

    private KnowledgeVoSupport() {
    }

    static String errorMessage(String errorCode) {
        String key = KnowledgeErrorCode.messageKey(errorCode);
        return key == null ? null : I18N.msg(key);
    }

    static String truncate(String text, int maxChars) {
        if (text == null) {
            return null;
        }
        if (text.length() <= maxChars) {
            return text;
        }
        int end = text.offsetByCodePoints(0, Math.min(maxChars, text.codePointCount(0, text.length())));
        return text.substring(0, end);
    }
}
