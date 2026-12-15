package com.youyu.framework.mq.enhancer.dlq;

import com.youyu.framework.mq.core.MqBackend;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 死信队列记录
 */
@Data
public class DeadLetterRecord {

    // ==================== 状态常量 ====================

    /** 待处理 */
    public static final int STATUS_PENDING = 0;
    /** 重放成功 */
    public static final int STATUS_REPLAYED = 1;
    /** 重放失败 */
    public static final int STATUS_REPLAY_FAILED = 2;
    /** 已忽略 */
    public static final int STATUS_IGNORED = 3;

    /** 来源类型：消费重试耗尽 */
    public static final String SOURCE_CONSUME = "CONSUME";
    /** 来源类型：投递失败快照（重试成功后物理删除） */
    public static final String SOURCE_DELIVERY = "DELIVERY";

    // ==================== 字段 ====================

    private Long id;
    private String messageId;
    /** 消费者服务名（spring.application.name），多服务共用一张表时区分来源 */
    private String serviceName;
    private String topic;
    /** 原始 Tag：重放必须带上，否则按 tag 订阅的消费者收不到 */
    private String tag;
    /** 原始 Key：业务 Key，排查反查用，无唯一性 */
    private String messageKey;
    private String consumerGroup;
    /** 原始消息体 JSON */
    private String payload;
    /** headers 用 JSON 序列化存储 */
    private String headersJson;
    private Integer finalRetryCount;
    private String lastErrorMessage;
    /** 截断存储的异常堆栈 */
    private String errorStackTrace;
    /** ROCKETMQ / KAFKA / REDIS_STREAM */
    private String mqBackend;
    /** 来源类型：CONSUME=消费重试耗尽 / DELIVERY=投递失败快照 */
    private String sourceType;
    /** 进入 DLQ 时间 */
    private LocalDateTime deadAt;
    /** 0=待处理 1=重放成功 2=重放失败 3=已忽略 */
    private Integer status;
    private LocalDateTime replayedAt;
    private String replayBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    // ==================== 工厂方法 ====================

    /**
     * 创建一条新的死信记录，自动填充 createTime / updateTime / deadAt / status=0
     */
    public static DeadLetterRecord create() {
        DeadLetterRecord record = new DeadLetterRecord();
        LocalDateTime now = LocalDateTime.now();
        record.setCreateTime(now);
        record.setUpdateTime(now);
        record.setDeadAt(now);
        record.setStatus(STATUS_PENDING);
        record.setSourceType(SOURCE_CONSUME);
        return record;
    }

    // ==================== 标记方法 ====================

    /** 标记为重放成功 */
    public void markReplayed(String replayBy) {
        this.setStatus(STATUS_REPLAYED);
        this.setReplayedAt(LocalDateTime.now());
        this.setReplayBy(replayBy);
        this.setUpdateTime(LocalDateTime.now());
    }

    /** 标记为重放失败 */
    public void markFailed(String errorMsg) {
        this.setStatus(STATUS_REPLAY_FAILED);
        this.setLastErrorMessage(errorMsg);
        this.setUpdateTime(LocalDateTime.now());
    }

    /** 标记为已忽略 */
    public void markIgnored() {
        this.setStatus(STATUS_IGNORED);
        this.setUpdateTime(LocalDateTime.now());
    }
}
