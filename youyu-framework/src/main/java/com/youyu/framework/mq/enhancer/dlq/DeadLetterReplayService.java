package com.youyu.framework.mq.enhancer.dlq;

import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * 死信重放服务
 * <p>
 * 通过 {@link YouYuMqTemplate#sendWithoutCompensation} 把死信消息重新投回原 topic：
 * <ul>
 *   <li>topic / tag / key 原样保留——RocketMQ 消费端按 tag 订阅，丢 tag 会导致消息投出去也没人消费；</li>
 *   <li>不走普通 send：普通 send 失败会再落一条补偿记录，把一次死信重放变成新的补偿噪音。</li>
 * </ul>
 * 所有操作限定当前服务，避免多服务共用一张死信表时串数据。
 */
@Slf4j
public class DeadLetterReplayService {

    /** 单次批量重放上限 */
    private static final int MAX_REPLAY_LIMIT = 500;

    private final DeadLetterRepository deadLetterRepository;
    private final YouYuMqTemplate mqTemplate;
    private final String serviceName;

    public DeadLetterReplayService(DeadLetterRepository deadLetterRepository,
                                   ObjectProvider<YouYuMqTemplate> mqTemplateProvider,
                                   String serviceName) {
        this.deadLetterRepository = deadLetterRepository;
        // 如未配置具体 backend 实现，send 会在运行时报错；先注入占位让 Bean 创建
        this.mqTemplate = mqTemplateProvider.getIfAvailable();
        this.serviceName = serviceName;
    }

    /**
     * 重放单条记录：允许「待处理」与「重放失败」两种状态，成功后标记为重放成功。
     *
     * @return true-已重放；false-记录不存在、不属于当前服务、状态不允许或发送失败
     */
    public boolean replayById(Long id, String operator) {
        if (mqTemplate == null) {
            log.warn("[DLQ] YouYuMqTemplate 未配置，无法重放");
            return false;
        }
        if (id == null) {
            return false;
        }

        var opt = deadLetterRepository.findById(id, serviceName);
        if (opt.isEmpty()) {
            log.warn("[DLQ] 未找到记录: id={}, service={}", id, serviceName);
            return false;
        }

        DeadLetterRecord record = opt.get();
        int status = record.getStatus();
        if (status != DeadLetterRecord.STATUS_PENDING
                && status != DeadLetterRecord.STATUS_REPLAY_FAILED) {
            log.info("[DLQ] 记录状态不允许重放，跳过: id={}, status={}", id, status);
            return false;
        }

        try {
            SendRequest request = new SendRequest(
                    record.getTopic(), record.getTag(), record.getPayload(), record.getMessageKey(), 0, null);
            mqTemplate.sendWithoutCompensation(request);
            record.markReplayed(operator);
            deadLetterRepository.update(record);
            log.info("[DLQ] 重放成功: id={}, service={}, topic={}, tag={}, messageId={}",
                    id, serviceName, record.getTopic(), record.getTag(), record.getMessageId());
            return true;
        } catch (Exception e) {
            log.error("[DLQ] 重放失败: id={}, topic={}, error={}", id, record.getTopic(), e.getMessage(), e);
            record.markFailed(e.getMessage());
            deadLetterRepository.update(record);
            return false;
        }
    }

    /**
     * 批量重放当前服务下所有待处理记录。
     *
     * @param limit 本次最多重放多少条（1~500，默认 100）
     * @return 成功重放条数
     */
    public int replayPending(Integer limit, String operator) {
        if (mqTemplate == null) {
            log.warn("[DLQ] YouYuMqTemplate 未配置，无法重放");
            return 0;
        }
        int effective = limit == null ? 100 : Math.max(1, Math.min(limit, MAX_REPLAY_LIMIT));
        List<DeadLetterRecord> records = deadLetterRepository.findPending(serviceName, effective);
        int success = 0;
        for (DeadLetterRecord record : records) {
            if (replayById(record.getId(), operator)) {
                success++;
            }
        }
        log.info("[DLQ] 批量重放完成: service={}, 扫描={}, 成功={}", serviceName, records.size(), success);
        return success;
    }
}
