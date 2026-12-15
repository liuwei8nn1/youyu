package com.youyu.framework.mq.enhancer.dlq;

import java.time.LocalDateTime;

/**
 * 死信记录视图（运维页面用）。
 * <p>
 * 列表查询不返回 {@link #payload} / {@link #headersJson} / {@link #errorStackTrace}（为 null），
 * 详情接口才返回，避免大字段拖慢分页。
 */
public record DeadLetterView(
        Long id,
        String serviceName,
        String messageId,
        String topic,
        String tag,
        String messageKey,
        String consumerGroup,
        String sourceType,
        Integer finalRetryCount,
        Integer status,
        String errorMessage,
        LocalDateTime deadAt,
        LocalDateTime replayedAt,
        String replayBy,
        LocalDateTime createTime,
        LocalDateTime updateTime,
        String payload,
        String headersJson,
        String errorStackTrace) {

    public static DeadLetterView of(DeadLetterRecord record, boolean withDetail) {
        return new DeadLetterView(
                record.getId(),
                record.getServiceName(),
                record.getMessageId(),
                record.getTopic(),
                record.getTag(),
                record.getMessageKey(),
                record.getConsumerGroup(),
                record.getSourceType(),
                record.getFinalRetryCount(),
                record.getStatus(),
                record.getLastErrorMessage(),
                record.getDeadAt(),
                record.getReplayedAt(),
                record.getReplayBy(),
                record.getCreateTime(),
                record.getUpdateTime(),
                withDetail ? record.getPayload() : null,
                withDetail ? record.getHeadersJson() : null,
                withDetail ? record.getErrorStackTrace() : null);
    }
}
