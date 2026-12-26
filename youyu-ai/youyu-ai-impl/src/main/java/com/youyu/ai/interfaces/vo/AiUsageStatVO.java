package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.AiUsageStat;
import lombok.Data;

import java.time.LocalDate;

/**
 * AI 用量日统计 VO（管理端只读观测）。
 */
@Data
public class AiUsageStatVO {

    private Long userId;
    private String sceneCode;
    private LocalDate statDate;
    private Integer callCount;
    private Integer successCount;
    private Integer failCount;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private Long costMicros;
    private Long totalProcessingTimeMs;

    public static AiUsageStatVO of(AiUsageStat stat) {
        AiUsageStatVO vo = new AiUsageStatVO();
        vo.setUserId(stat.getUserId());
        vo.setSceneCode(stat.getSceneCode());
        vo.setStatDate(stat.getStatDate());
        vo.setCallCount(stat.getCallCount());
        vo.setSuccessCount(stat.getSuccessCount());
        vo.setFailCount(stat.getFailCount());
        vo.setPromptTokens(stat.getPromptTokens());
        vo.setCompletionTokens(stat.getCompletionTokens());
        vo.setTotalTokens(stat.getTotalTokens());
        vo.setCostMicros(stat.getCostMicros());
        vo.setTotalProcessingTimeMs(stat.getTotalProcessingTimeMs());
        return vo;
    }
}