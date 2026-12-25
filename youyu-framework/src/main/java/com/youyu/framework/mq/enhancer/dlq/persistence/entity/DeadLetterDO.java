package com.youyu.framework.mq.enhancer.dlq.persistence.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.*;
import com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler;
import lombok.Data;

/**
 * MQ 死信队列表数据对象（默认表名 {@value #TABLE_NAME}）
 * <p>
 * 与领域模型 {@link com.youyu.framework.mq.enhancer.dlq.DeadLetterRecord}
 * 字段一一对应，仓储实现里用 {@code BeanUtils.copyProperties} 互转。
 * <p>
 * 配置了 {@code youyu.mq.dlq.table-name} 时，
 * 实际表名由 {@code DynamicTableNameInnerInterceptor} 在 SQL prepare 阶段替换。
 */
@Data
@TableName(value = DeadLetterDO.TABLE_NAME, autoResultMap = true)
public class DeadLetterDO {

    /** 默认表名（{@code youyu.mq.dlq.table-name} 未配置时生效） */
    public static final String TABLE_NAME = "yy_mq_dead_letter";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 业务消息ID */
    private String messageId;

    /** 消费者服务名（spring.application.name），多服务共用一张表时区分来源 */
    private String serviceName;

    /** 原始 Topic */
    private String topic;

    /** 原始 Tag：重放必须带上，否则按 tag 订阅的消费者收不到 */
    private String tag;

    /** 原始 Key：业务 Key，排查反查用，无唯一性 */
    private String messageKey;

    /** 消费者组 */
    private String consumerGroup;

    /** 原始消息体 */
    private String payload;

    /** headers 用 JSON 序列化存储（列类型 JSONB） */
    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String headersJson;

    /** 耗尽时重试次数 */
    private Integer finalRetryCount;

    /** 最后一次异常信息 */
    private String lastErrorMessage;

    /** 截断存储的异常堆栈 */
    private String errorStackTrace;

    /** 来源底层：ROCKETMQ / KAFKA / REDIS_STREAM */
    private String mqBackend;

    /** 来源类型：CONSUME=消费重试耗尽 / DELIVERY=投递失败快照 */
    private String sourceType;

    /** 进入 DLQ 时间 */
    private LocalDateTime deadAt;

    /** 0=待处理 1=重放成功 2=重放失败 3=已忽略 */
    private Integer status;

    /** 重放时间 */
    private LocalDateTime replayedAt;

    /** 重放操作人 */
    private String replayBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    // ==================== 列名常量（QueryWrapper 用，避免手写字符串拼错） ====================
    public static final String ID = "id";
    public static final String MESSAGE_ID = "message_id";
    public static final String SERVICE_NAME = "service_name";
    public static final String TOPIC = "topic";
    public static final String TAG = "tag";
    public static final String MESSAGE_KEY = "message_key";
    public static final String CONSUMER_GROUP = "consumer_group";
    public static final String PAYLOAD = "payload";
    public static final String HEADERS_JSON = "headers_json";
    public static final String FINAL_RETRY_COUNT = "final_retry_count";
    public static final String LAST_ERROR_MESSAGE = "last_error_message";
    public static final String ERROR_STACK_TRACE = "error_stack_trace";
    public static final String MQ_BACKEND = "mq_backend";
    public static final String SOURCE_TYPE = "source_type";
    public static final String DEAD_AT = "dead_at";
    public static final String STATUS = "status";
    public static final String REPLAYED_AT = "replayed_at";
    public static final String REPLAY_BY = "replay_by";
    public static final String CREATE_TIME = "create_time";
    public static final String UPDATE_TIME = "update_time";
}
