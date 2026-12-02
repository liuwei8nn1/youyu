package com.youyu.framework.mq.compensation.admin;

import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;

import java.time.LocalDateTime;

/**
 * 补偿记录视图（运维页面用）。
 * <p>
 * 列表查询不返回 {@link #messageBody}（为 null），详情接口才返回，避免大字段拖慢分页。
 */
public record CompensationRecordView(
        Long id,
        String serviceName,
        String messageId,
        String topic,
        String tag,
        String messageKey,
        Integer retryCount,
        Integer maxRetryCount,
        Integer status,
        Long delayMillis,
        String errorMessage,
        LocalDateTime nextRetryTime,
        LocalDateTime createTime,
        LocalDateTime updateTime,
        String messageBody) {

    public static CompensationRecordView of(MessageCompensationRecord record) {
        return new CompensationRecordView(
                record.getId(),
                record.getServiceName(),
                record.getMessageId(),
                record.getTopic(),
                record.getTag(),
                record.getMessageKey(),
                record.getRetryCount(),
                record.getMaxRetryCount(),
                record.getStatus(),
                record.getDelayMillis(),
                record.getErrorMessage(),
                record.getNextRetryTime(),
                record.getCreateTime(),
                record.getUpdateTime(),
                record.getMessageBody());
    }
}
