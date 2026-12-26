package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.AiCallRecord;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 调用账本记录 VO（管理端只读观测）。
 */
@Data
public class AiCallRecordVO {

    private Long id;
    private Long conversationId;
    private Long turnId;
    private Long userId;
    private String sceneCode;
    private String providerCode;
    private String callType;
    private String model;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private Long costMicros;
    private Integer status;
    private String errorCode;
    private Long processingTimeMs;
    private String requestContent;
    private String responseContent;
    private String traceId;
    private LocalDateTime createTime;

    public static AiCallRecordVO of(AiCallRecord record, boolean includeContent) {
        AiCallRecordVO vo = new AiCallRecordVO();
        vo.setId(record.getId());
        vo.setConversationId(record.getConversationId());
        vo.setTurnId(record.getTurnId());
        vo.setUserId(record.getUserId());
        vo.setSceneCode(record.getSceneCode());
        vo.setProviderCode(record.getProviderCode());
        vo.setCallType(record.getCallType());
        vo.setModel(record.getModel());
        vo.setPromptTokens(record.getPromptTokens());
        vo.setCompletionTokens(record.getCompletionTokens());
        vo.setTotalTokens(record.totalTokens());
        vo.setCostMicros(record.getCostMicros());
        vo.setStatus(record.getStatus());
        vo.setErrorCode(record.getErrorCode());
        vo.setProcessingTimeMs(record.getProcessingTimeMs());
        if (includeContent) {
            vo.setRequestContent(record.getRequestContent());
            vo.setResponseContent(record.getResponseContent());
        }
        vo.setTraceId(record.getTraceId());
        vo.setCreateTime(record.getCreateTime());
        return vo;
    }
}