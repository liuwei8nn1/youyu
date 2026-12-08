package com.youyu.framework.mq.compensation.domain.model;

import com.youyu.common.enums.ValueEnum;
import com.youyu.common.enums.ValueEnumLookup;
import lombok.Data;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * MQ 消息补偿记录（领域模型）
 * <p>
 * 职责：
 * 1. 记录发送失败的 MQ 消息
 * 2. 跟踪重试次数和状态
 * 3. 支持指数退避重试策略
 * <p>
 * 状态流转：
 * <pre>
 * 0 待处理 ──被补偿任务取走── 1 处理中 ──重发成功── 2 成功（终态）
 *                ▲                        └──重发失败──┬─ 未达上限 → 回到 0（退避后重试）
 *                └──── 处理中超时回收 ────────────────┘─ 已达上限 → 3 失败（终态，需人工介入）
 * </pre>
 */
@Data
public class MessageCompensationRecord {

    /** 主键ID */
    private Long id;

    /** 消息ID（业务唯一标识） */
    private String messageId;

    /**
     * 生产者服务名（{@code spring.application.name}）
     * <p>
     * 多个服务共用一个库/表时，运维页面据此区分「这条补偿属于哪个服务」；
     * 写入方由 {@code DefaultYouYuMqTemplate} 自动填充，业务无需处理。
     */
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

    /**
     * 状态: 0=待处理 1=处理中 2=成功 3=失败
     * @see Status
     */
    private Integer status;

    /**
     * 记录类型: 0=发送失败补偿 1=严格模式预写
     * <p>
     * 两者共用同一张表与同一套状态机；唯一差别是严格模式记录发送成功后物理删除，
     * 普通补偿记录标记 status=2 保留（供统计与排查）。
     */
    private Integer recordType;

    /**
     * 原始延时毫秒数（0=无延时，补偿重发时原样保留）
     * <p>
     * 不再使用 RocketMQ 固定 18 级 delayLevel，统一走毫秒数。
     */
    private Long delayMillis;

    /** 错误信息 */
    private String errorMessage;

    /** 下次重试时间 */
    private LocalDateTime nextRetryTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    // ==================== 状态常量 ====================

    public static final int STATUS_PENDING = 0;      // 待处理
    public static final int STATUS_PROCESSING = 1;   // 处理中
    public static final int STATUS_SUCCESS = 2;      // 成功
    public static final int STATUS_FAILED = 3;       // 失败

    /** 记录类型：发送失败补偿（发送失败后由框架事后落表） */
    public static final int TYPE_COMPENSATION = 0;
    /** 记录类型：严格模式预写（业务事务内落表，事务提交后发送，成功即物理删除） */
    public static final int TYPE_STRICT_PREWRITE = 1;

    /**
     * 状态: 0=待处理 1=处理中 2=成功 3=失败
     */
    @Getter
    public enum Status implements ValueEnum<Status, Integer> {
        PENDING(0, "待处理"),
        PROCESSING(1, "处理中"),
        SUCCESS(2, "成功"),
        FAILED(3, "失败");
        private final Integer value;
        private final String label;

        private static final ValueEnumLookup<Status, Integer> LOOKUP = ValueEnumLookup.byClass(Status.class);

        Status(Integer value, String label) {
            this.value = value;
            this.label = label;
        }

        /**
         * 根据状态值获取枚举实例
         *
         * @param value 状态值
         * @return 匹配的枚举实例，未匹配时返回 null
         */
        public static Status of(Integer value) {
            return LOOKUP.of(value);
        }
    }

    // ==================== 工厂方法 ====================

    /**
     * 创建新的补偿记录（无延时、无 tag、无 key）
     */
    public static MessageCompensationRecord create(String messageId, String topic, String tag,
                                                    String messageBody, int maxRetryCount) {
        return create(messageId, topic, tag, null, messageBody, maxRetryCount, 0L);
    }

    /**
     * 创建新的补偿记录
     *
     * @param messageId     消息ID
     * @param topic         纯 Topic（不要拼 tag）
     * @param tag           Tag（可留空）
     * @param messageKey    Key（业务 Key，排查反查用，可留空）
     * @param messageBody   消息体
     * @param maxRetryCount 最大重试次数
     * @param delayMillis   原始延时毫秒数（0=无延时）
     */
    public static MessageCompensationRecord create(String messageId, String topic, String tag,
                                                    String messageKey, String messageBody,
                                                    int maxRetryCount, long delayMillis) {
        MessageCompensationRecord record = new MessageCompensationRecord();
        record.setMessageId(messageId);
        record.setTopic(topic);
        record.setTag(tag);
        record.setMessageKey(messageKey);
        record.setMessageBody(messageBody);
        record.setRetryCount(0);
        record.setMaxRetryCount(maxRetryCount);
        record.setStatus(Status.PENDING.getValue());
        record.setRecordType(TYPE_COMPENSATION);
        record.setDelayMillis(delayMillis);
        record.setNextRetryTime(LocalDateTime.now());
        record.setCreateTime(LocalDateTime.now());
        record.setUpdateTime(LocalDateTime.now());
        return record;
    }

    /**
     * 创建严格模式预写记录（recordType=1）
     * <p>
     * 与普通补偿记录的三个区别：
     * <ol>
     *   <li>在业务事务内落表（参与业务事务：回滚即消失，不产生幽灵记录），
     *       事务提交后才由 afterCommit 钩子发送；</li>
     *   <li>next_retry_time = now + graceSeconds —— 扫描条件
     *       （status=0 AND next_retry_time &lt;= now）天然保证宽限期内不会被补偿任务接管，
     *       给业务线程"提交后立即发送并删除"留出窗口；正确性由逐条 CAS 抢占兜底，
     *       宽限期只减少无谓竞争；</li>
     *   <li>发送成功后物理删除（普通补偿记录标记 status=2 保留）。</li>
     * </ol>
     *
     * @param graceSeconds 宽限期秒数（来自 {@code youyu.mq.compensation.strict-grace-seconds}）
     */
    public static MessageCompensationRecord createStrict(String messageId, String topic, String tag,
                                                          String messageKey, String messageBody,
                                                          int maxRetryCount, long delayMillis, int graceSeconds) {
        MessageCompensationRecord record = create(messageId, topic, tag, messageKey,
                messageBody, maxRetryCount, delayMillis);
        record.setRecordType(TYPE_STRICT_PREWRITE);
        record.setNextRetryTime(LocalDateTime.now().plusSeconds(graceSeconds));
        return record;
    }

    // ==================== 状态转换方法 ====================

    /**
     * 标记为处理中
     */
    public void markAsProcessing() {
        this.status = Status.PROCESSING.getValue();
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 标记为成功
     */
    public void markAsSuccess() {
        this.status = Status.SUCCESS.getValue();
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 标记为失败（终态，需人工介入）
     * <p>
     * 注意：状态为 3 的记录不在补偿任务的扫描范围内，
     * 只能由运维修改状态（或调用运维入口的重置操作）才会重新被重试。
     *
     * @param errorMessage 错误信息
     */
    public void markAsFailed(String errorMessage) {
        this.status = Status.FAILED.getValue();
        this.errorMessage = errorMessage;
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 标记为"等待下一次重试"（保持待处理状态）
     * <p>
     * 与 {@link #markAsFailed(String)} 的区别：
     * - 本方法只记录错误信息，status 仍为 0（待处理），因此会被下一轮补偿任务重新扫到
     * - 配合 {@link #increaseRetryCount(int)} 设置的 next_retry_time 实现指数退避
     * <p>
     * 为什么必须有这个方法：扫描条件只取 status=0，若重试失败就无条件置为 3，
     * 则一进入失败分支就再也不会被扫到，最大重试次数与退避策略均会失效。
     *
     * @param errorMessage 错误信息
     */
    public void markAsRetrying(String errorMessage) {
        this.status = Status.PENDING.getValue();
        this.errorMessage = errorMessage;
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 增加重试次数并计算下次重试时间（指数退避）
     * <p>
     * 重试间隔：baseInterval * 2^(n-1)，上限 24 小时防止极端配置或溢出
     * <p>
     * 调用后必须保持 status=0（参见 {@link #markAsRetrying(String)}），
     * 否则 next_retry_time 到点也不会被扫描 SQL 取到。
     */
    public void increaseRetryCount(int baseIntervalSeconds) {
        this.retryCount++;
        long maxDelaySeconds = 24 * 60 * 60L; // 24 小时上限
        long delaySeconds;
        // 位移超过 60 次会溢出，这里限制重试次数最多影响 30 次（2^29 ≈ 5.3e8 秒远超上限）
        if (this.retryCount <= 1) {
            delaySeconds = baseIntervalSeconds;
        } else {
            long exponent = 1L << Math.min(this.retryCount - 1, 30);
            delaySeconds = Math.min((long) baseIntervalSeconds * exponent, maxDelaySeconds);
        }
        this.nextRetryTime = LocalDateTime.now().plusSeconds(delaySeconds);
        this.updateTime = LocalDateTime.now();
    }

    /**
     * 判断是否可以重试
     *
     * @return true-可以重试，false-达到最大重试次数
     */
    public boolean canRetry() {
        return this.retryCount < this.maxRetryCount;
    }

    /**
     * 判断是否需要人工介入
     *
     * @return true-需要人工介入
     */
    public boolean needsManualIntervention() {
        return !canRetry() && Objects.equals(this.status, Status.FAILED.getValue());
    }

    /**
     * 判断是否到达重试时间
     *
     * @return true-已到达重试时间
     */
    public boolean isReadyForRetry() {
        return this.status == STATUS_PENDING 
            && this.nextRetryTime != null 
            && !this.nextRetryTime.isAfter(LocalDateTime.now());
    }
}