package com.youyu.ai.domain.model;

/**
 * 资料处理链路的可预期失败：携带失败码，由应用层落 {@code yy_ai_knowledge_doc.error_code}。
 */
public class KnowledgeProcessException extends RuntimeException {

    private final String errorCode;

    public KnowledgeProcessException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public KnowledgeProcessException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }
}