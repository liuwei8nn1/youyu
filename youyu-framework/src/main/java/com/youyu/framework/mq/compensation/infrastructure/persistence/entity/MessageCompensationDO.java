package com.youyu.framework.mq.compensation.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * MQ 消息补偿表数据对象（默认表名 {@value #TABLE_NAME}）
 * <p>
 * 与领域模型 {@link com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord}
 * 字段一一对应，仓储实现里用 {@code BeanUtils.copyProperties} 互转。
 * <p>
 * 配置了 {@code youyu.mq.compensation.table-name} 时，
 * 实际表名由 {@code DynamicTableNameInnerInterceptor} 在 SQL prepare 阶段替换。
 */
@Data
@TableName(MessageCompensationDO.TABLE_NAME)
public class MessageCompensationDO {

    /** 默认表名（{@code youyu.mq.compensation.table-name} 未配置时生效） */
    public static final String TABLE_NAME = "yy_mq_message_compensation";

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 消息ID（业务唯一标识） */
    private String messageId;

    /** 生产者服务名（spring.application.name），多服务共用一张表时用于隔离 */
    private String serviceName;

    /** Topic（纯 topic，不要拼 tag） */
    private String topic;

    /** Tag（消息子分类，可留空） */
    private String tag;

    /** Key（业务 Key：排查反查用，无唯一性约束，内容由业务自定义，可留空） */
    private String messageKey;

    /** 消息体（JSON字符串） */
    private String messageBody;

    /** 重试次数 */
    private Integer retryCount;

    /** 最大重试次数 */
    private Integer maxRetryCount;

    /** 状态: 0=待处理 1=处理中 2=成功 3=失败(需人工介入) */
    private Integer status;

    /** 记录类型: 0=发送失败补偿, 1=严格模式预写(事务内落表,提交后发送,成功即删) */
    private Integer recordType;

    /** 原始延时毫秒数（0=无延时，重发时原样保留） */
    private Long delayMillis;

    /** 错误信息 */
    private String errorMessage;

    /** 下次重试时间 */
    private LocalDateTime nextRetryTime;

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
    public static final String MESSAGE_BODY = "message_body";
    public static final String RETRY_COUNT = "retry_count";
    public static final String MAX_RETRY_COUNT = "max_retry_count";
    public static final String STATUS = "status";
    public static final String RECORD_TYPE = "record_type";
    public static final String DELAY_MILLIS = "delay_millis";
    public static final String ERROR_MESSAGE = "error_message";
    public static final String NEXT_RETRY_TIME = "next_retry_time";
    public static final String CREATE_TIME = "create_time";
    public static final String UPDATE_TIME = "update_time";
}
