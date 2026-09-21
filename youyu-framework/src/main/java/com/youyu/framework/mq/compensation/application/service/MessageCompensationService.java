package com.youyu.framework.mq.compensation.application.service;

import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.mq.compensation.config.MqCompensationProperties;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.messaging.support.MessageBuilder;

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
 * 在 {@code mq.compensation.schedule.enabled=true} 时装配，<b>默认不装配</b>）；
 * 也可以自己注入本 Bean 交给 XXL-Job 等分布式调度调用 {@link #execute()}。
 * 统计 / 分页查询 / 重置等运维能力见 {@code MessageCompensationAdminRepository}，
 * 框架不内置 HTTP 入口，需要管理页面时由业务自己写 Controller 包一层。
 */
@Slf4j
@RequiredArgsConstructor
public class MessageCompensationService {

    private final MessageCompensationRepository compensationRepository;
    private final RocketMQTemplate rocketMQTemplate;
    private final MqCompensationProperties properties;

    /**
     * 一轮补偿的执行结果
     *
     * @param scanned       本轮拉取到的记录数
     * @param success       重发成功的记录数
     * @param retryScheduled 重发失败但仍有重试机会、已排入下次重试的记录数
     * @param abandoned     达到最大重试次数、转入人工介入（status=3）的记录数
     */
    public record CompensationResult(int scanned, int success, int retryScheduled, int abandoned) {

        public static CompensationResult empty() {
            return new CompensationResult(0, 0, 0, 0);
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
     * 注意：
     * 1. 本方法使用 synchronized 保证单机线程安全
     * 2. 分布式环境下，建议外部调用方使用分布式锁（如 Redisson）避免多实例重复执行；
     *    锁只能降低并发开销，真正的"不重复重发"由逐条抢占（{@code markAsProcessing}）保证，
     *    因为锁租约到期后其他实例仍可能进入
     * 3. 如果使用分布式任务调度框架（如 XXL-Job），由其保证单实例执行即可
     *
     * @return 本轮执行结果，用于日志与上层运维功能回显
     */
    public synchronized CompensationResult execute() {
        log.info("开始执行 MQ 消息补偿任务");

        Duration processingTimeout = Duration.ofSeconds(properties.getProcessingTimeoutSeconds());
        List<MessageCompensationRecord> compensations =
            compensationRepository.findPendingCompensations(properties.getBatchSize(), processingTimeout);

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
            String failReason = null;

            try {
                // 乐观抢占：租约过期或无锁的多实例下，只有把这条记录从原状态改成"处理中"成功的实例才继续
                int expectedStatus = record.getStatus();
                if (!compensationRepository.markAsProcessing(record.getId(), expectedStatus)) {
                    claimedByOthersCount++;
                    log.debug("记录已被其他实例抢占，本次跳过，messageId: {}", record.getMessageId());
                    continue;
                }
                record.markAsProcessing();

                // 重新发送 MQ 消息
                String destination = record.getTopic();
                if (record.getTag() != null && !record.getTag().isEmpty()) {
                    destination += ":" + record.getTag();
                }

                rocketMQTemplate.syncSend(
                    destination,
                    MessageBuilder.withPayload(record.getMessageBody()).build()
                );

                // 标记为成功
                record.markAsSuccess();
                compensationRepository.update(record);

                successCount++;
                log.info("补偿成功，messageId: {}, destination: {}", record.getMessageId(), destination);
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
            compensations.size(), successCount, retryCount, manualInterventionCount);

        log.info("MQ 消息补偿任务完成，总数: {}, 成功: {}, 待下次重试: {}, 需人工介入: {}, 已被其他实例抢占: {}",
            result.scanned(), result.success(), result.retryScheduled(), result.abandoned(),
            claimedByOthersCount);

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
}
