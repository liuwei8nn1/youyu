package com.youyu.framework.mq.compensation.application.service;

import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;

/**
 * MQ 消息补偿应用服务
 * <p>
 * 职责：
 * 1. 扫描待处理的补偿记录（含"处理中"超时回收）
 * 2. 重新发送 MQ 消息
 * 3. 按重试结果推进状态机：成功 → 2；失败但未达上限 → 回到 0 并退避；已达上限 → 3（终态）
 * <p>
 * 触发方式：
 * 本类只提供执行逻辑，不自带调度。框架提供了可选的 {@code MqCompensationTask}（由 youyu-starter
 * 在 {@code youyu.mq.compensation.schedule.enabled=true} 时装配，<b>默认不装配</b>）；
 * 也可以自己注入本 Bean 交给 XXL-Job 等分布式调度调用 {@link #execute()}。
 * 统计 / 分页查询 / 重置等运维能力见 {@code MessageCompensationAdminRepository}，
 * 框架不内置 HTTP 入口，需要管理页面时由业务自己写 Controller 包一层。
 */
@Slf4j
public class MessageCompensationService {

    private final MessageCompensationRepository compensationRepository;
    private final YouYuMqTemplate youYuMqTemplate;
    private final MqCompensationProperties properties;
    /**
     * 当前服务名（spring.application.name）。
     * <p>
     * 多服务共用一张补偿表时，扫描必须带上它，否则会把其他服务的消息也捞过来重发。
     * 为 null 表示不隔离（仅用于单服务独占表或单元测试）。
     */
    private final String serviceName;

    public MessageCompensationService(MessageCompensationRepository compensationRepository,
                                      YouYuMqTemplate youYuMqTemplate,
                                      MqCompensationProperties properties) {
        this(compensationRepository, youYuMqTemplate, properties, null);
    }

    public MessageCompensationService(MessageCompensationRepository compensationRepository,
                                      YouYuMqTemplate youYuMqTemplate,
                                      MqCompensationProperties properties,
                                      String serviceName) {
        this.compensationRepository = compensationRepository;
        this.youYuMqTemplate = youYuMqTemplate;
        this.properties = properties;
        this.serviceName = serviceName;
    }

    /**
     * 一轮补偿的执行结果
     *
     * @param scanned        本轮拉取到的记录数
     * @param success        重发成功的记录数
     * @param retryScheduled 重发失败但仍有重试机会、已排入下次重试的记录数
     * @param abandoned      达到最大重试次数、转入人工介入（status=3）的记录数
     * @param skippedByLock  被其他实例抢占跳过的记录数
     */
    public record CompensationResult(int scanned, int success, int retryScheduled, int abandoned, int skippedByLock) {

        public static CompensationResult empty() {
            return new CompensationResult(0, 0, 0, 0, 0);
        }
    }

    /**
     * 执行补偿任务
     * <p>
     * 状态机（关键约束：重试失败的记录必须留在待处理状态，否则永远不会再被扫到）：
     * <ol>
     *   <li>拉取 status=0 且 next_retry_time 到点的记录，以及超时未结束的 status=1 记录</li>
     *   <li>逐条乐观抢占（带状态条件的 UPDATE），抢到了才置为处理中并重发</li>
     *   <li>成功 → status=2（终态）</li>
     *   <li>失败且 retry_count &lt; max_retry_count → retry_count+1、按指数退避设置 next_retry_time、
     *       状态回到 0，等待下一轮</li>
     *   <li>失败且已达上限 → status=3，需要人工介入（或运维侧重置）</li>
     * </ol>
     * <p>
     * 并发安全说明：
     * <ol>
     *   <li>{@code synchronized} 保证<b>同一 JVM 内</b>不会有两个线程并发执行
     *       （纵深防御，配合外部分布式锁/调度框架的单实例保证）；</li>
     *   <li>多实例下的真正防重由逐条 CAS 抢占（{@code markAsProcessing}）兜底，
     *       即使 {@code synchronized} 和分布式锁同时失效，同一条消息也只会被重发一次；</li>
     *   <li>如果使用分布式任务调度框架（如 XXL-Job），由其保证单实例执行即可。</li>
     * </ol>
     *
     * @return 本轮执行结果，用于日志与上层运维功能回显
     */
    public synchronized CompensationResult execute() {
        log.info("开始执行 MQ 消息补偿任务");

        Duration processingTimeout = Duration.ofSeconds(properties.getProcessingTimeoutSeconds());
        List<MessageCompensationRecord> compensations =
            compensationRepository.findPendingCompensations(serviceName, properties.getBatchSize(), processingTimeout);

        if (CollectionUtil.isEmpty(compensations)) {
            log.debug("没有需要补偿的消息");
            return CompensationResult.empty();
        }

        log.info("找到 {} 条待补偿消息", compensations.size());

        int successCount = 0;
        int retryCount = 0;
        int manualInterventionCount = 0;
        int claimedByOthersCount = 0;

        for (MessageCompensationRecord record : compensations) {
            String failReason;

            try {
                // 乐观抢占：租约过期或无锁的多实例下，只有把这条记录从原状态改成"处理中"成功的实例才继续
                int expectedStatus = record.getStatus();
                if (!compensationRepository.markAsProcessing(record.getId(), expectedStatus)) {
                    claimedByOthersCount++;
                    log.debug("记录已被其他实例抢占，本次跳过，messageId: {}", record.getMessageId());
                    continue;
                }
                record.markAsProcessing();

                // 重新发送 MQ 消息（topic / tag / key / delay 分别保留，不用拼 destination）
                long delayMillis = record.getDelayMillis() != null ? record.getDelayMillis() : 0L;
                SendRequest request = SendRequest.delayed(
                        record.getTopic(),
                        record.getTag(),
                        record.getMessageKey(),
                        record.getMessageBody(),
                        delayMillis);
                // 不能调普通 send：它会吞掉失败并再落一条新补偿记录，
                // 导致原记录被误标成功、新记录不断堆积
                youYuMqTemplate.sendWithoutCompensation(request);

                // 标记为成功
                record.markAsSuccess();
                compensationRepository.update(record);

                successCount++;
                log.info("补偿成功：messageId={}, topic={}, tag={}, key={}, delayMillis={}",
                        record.getMessageId(), record.getTopic(), record.getTag(),
                        record.getMessageKey(), delayMillis);
                continue;

            } catch (Exception e) {
                failReason = e.getMessage();
                log.warn("补偿重发失败，messageId: {}, retryCount: {}/{}",
                    record.getMessageId(), record.getRetryCount(), record.getMaxRetryCount(), e);
            }

            // 失败分支：必须区分"还能重试"和"已达上限"
            handleFailure(record, failReason);
            if (record.getStatus() == MessageCompensationRecord.STATUS_PENDING) {
                retryCount++;
            } else {
                manualInterventionCount++;
            }
        }

        CompensationResult result = new CompensationResult(
            compensations.size(), successCount, retryCount, manualInterventionCount, claimedByOthersCount);

        log.info("MQ 消息补偿任务完成，拉取: {}, 成功: {}, 待下次重试: {}, 需人工介入: {}, 已被其他实例抢占: {}",
            result.scanned(), result.success(), result.retryScheduled(), result.abandoned(),
            result.skippedByLock());

        if (manualInterventionCount > 0) {
            log.error("【需要人工介入】{} 条消息已达最大重试次数（status=3），" +
                "请排查 MQ 可用性后通过运维功能重置或手工修改补偿表状态", manualInterventionCount);
        }

        return result;
    }

    /**
     * 处理重发失败后的状态推进
     *
     * @param record     补偿记录
     * @param failReason 失败原因
     */
    private void handleFailure(MessageCompensationRecord record, String failReason) {
        try {
            if (record.canRetry()) {
                // 仍有机会：增加重试次数、计算退避时间，并保持"待处理"状态等待下一轮扫描
                record.increaseRetryCount(properties.getRetryIntervalSeconds());
                record.markAsRetrying(failReason);
                compensationRepository.update(record);

                log.warn("已排入下次重试，messageId: {}, retryCount: {}/{}, nextRetryTime: {}",
                    record.getMessageId(), record.getRetryCount(),
                    record.getMaxRetryCount(), record.getNextRetryTime());
            } else {
                // 达到最大重试次数：置为终态，等待人工介入
                record.markAsFailed(failReason);
                compensationRepository.update(record);

                log.error("补偿超过最大重试次数，转人工介入，messageId: {}, retryCount: {}",
                    record.getMessageId(), record.getRetryCount());
            }
        } catch (Exception updateException) {
            // 状态回写失败不能中断整批补偿，否则一条脏数据会阻塞后续消息
            log.error("【严重】补偿记录状态回写失败，messageId: {}", record.getMessageId(), updateException);
        }
    }

    // ==================== 严格模式（事务内预写，提交后发送） ====================

    /**
     * 严格模式第一步：在业务<b>当前事务内</b>落一条预写记录
     * <p>
     * 由 {@code DefaultYouYuMqTemplate#sendStrict} 在校验"存在活动事务"后调用。
     * 记录与业务变更同事务：业务回滚记录随之消失（不产生幽灵记录），提交后才可见。
     * 记录的 {@code record_type=1}、{@code next_retry_time = now + strict-grace-seconds}，
     * 宽限期内补偿扫描器不会接管（见 {@link MessageCompensationRecord#createStrict}）。
     *
     * @return 已落库的记录（含生成的主键 id），供注册 afterCommit 钩子使用
     */
    public MessageCompensationRecord prepareStrict(String messageId, String topic, String tag,
                                                   String messageKey, String messageBody, long delayMillis) {
        MessageCompensationRecord record = MessageCompensationRecord.createStrict(
                messageId, topic, tag, messageKey, messageBody,
                properties.getMaxRetryCount(), delayMillis, properties.getStrictGraceSeconds());
        record.setServiceName(serviceName);
        compensationRepository.save(record);
        return record;
    }

    /**
     * 严格模式第二步：事务提交后的发送钩子（afterCommit，由模板注册，业务无感）
     * <p>
     * 状态推进与普通补偿完全同构，只是成功动作不同：
     * <ol>
     *   <li>CAS 抢占（与补偿任务同一道防重关卡）——抢不到说明宽限期已过且扫描器已接管，直接跳过；</li>
     *   <li>按记录字段重建 {@link SendRequest} 重发（与扫描器重发路径完全一致，含延时消息）；</li>
     *   <li>成功 → 物理删除记录（严格模式的成功不留痕）；</li>
     *   <li>失败 → 复用 {@link #handleFailure}：未达上限回 PENDING 退避，达到上限转人工（status=3）。</li>
     * </ol>
     * 崩溃窗口分析：钩子执行前崩溃 → 记录仍在 PENDING，宽限期后由扫描器接管；
     * 抢占后崩溃 → status=1 由 processing-timeout 回收。两个窗口都已关闭，
     * 这正是严格模式相对"提交后发送"的核心收益。
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void deliverStrict(MessageCompensationRecord record) {
        // 挂起 afterCommit 线程仍绑定的业务事务资源。与补偿扫描一致，各次写库独立提交，发送时不持有行锁。
        String messageId = record.getMessageId();
        try {
            if (!compensationRepository.markAsProcessing(record.getId(), MessageCompensationRecord.STATUS_PENDING)) {
                log.info("严格模式记录已被补偿任务接管，本线程跳过发送，messageId: {}", messageId);
                return;
            }
            record.markAsProcessing();

            long delayMillis = record.getDelayMillis() != null ? record.getDelayMillis() : 0L;
            SendRequest request = SendRequest.delayed(record.getTopic(), record.getTag(),
                    record.getMessageKey(), record.getMessageBody(), delayMillis);
            youYuMqTemplate.sendWithoutCompensation(request);

            compensationRepository.deleteById(record.getId());
            log.info("严格模式发送成功，预写记录已删除：messageId={}, topic={}, tag={}",
                    messageId, record.getTopic(), record.getTag());
        } catch (Exception e) {
            log.warn("严格模式发送失败，转入补偿状态机推进，messageId: {}", messageId, e);
            handleFailure(record, e.getMessage());
        }
    }
}