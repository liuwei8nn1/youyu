package com.youyu.framework.mq.enhancer.dlq;

import com.youyu.framework.mq.core.YouYuMqTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * 死信重放服务
 * <p>
 * 通过 {@link YouYuMqTemplate} 将死信消息重新投回原 topic，
 * 会走新的增强链（幂等检查 / TraceId 注入）——这是期望的行为。
 */
@Slf4j
public class DeadLetterReplayService {

    private final DeadLetterRepository deadLetterRepository;
    private final YouYuMqTemplate mqTemplate;

    public DeadLetterReplayService(DeadLetterRepository deadLetterRepository,
                                   ObjectProvider<YouYuMqTemplate> mqTemplateProvider) {
        this.deadLetterRepository = deadLetterRepository;
        // 如未配置具体 backend 实现，send 会在运行时报错；先注入占位让 Bean 创建
        this.mqTemplate = mqTemplateProvider.getIfAvailable();
    }

    /**
     * 重放单条记录
     */
    public boolean replayById(Long id) {
        if (mqTemplate == null) {
            log.warn("[DLQ] YouYuMqTemplate 未配置，无法重放");
            return false;
        }

        var opt = deadLetterRepository.findById(id);
        if (opt.isEmpty()) {
            log.warn("[DLQ] 未找到记录: id={}", id);
            return false;
        }

        DeadLetterRecord record = opt.get();
        if (record.getStatus() != DeadLetterRecord.STATUS_PENDING) {
            log.info("[DLQ] 记录非待处理状态，跳过: id={}, status={}", id, record.getStatus());
            return false;
        }

        try {
            mqTemplate.send(record.getTopic(), record.getPayload());
            record.markReplayed("system");
            deadLetterRepository.update(record);
            log.info("[DLQ] 重放成功: id={}, topic={}, messageId={}", id, record.getTopic(), record.getMessageId());
            return true;
        } catch (Exception e) {
            log.error("[DLQ] 重放失败: id={}, topic={}, error={}", id, record.getTopic(), e.getMessage(), e);
            record.markFailed(e.getMessage());
            deadLetterRepository.update(record);
            return false;
        }
    }

    /**
     * 批量重放指定 topic 下所有待处理记录
     */
    public int replayBatchByTopic(String topic) {
        return replayBatchInternal(deadLetterRepository.findPendingByTopic(topic, 1000));
    }

    /**
     * 批量重放所有待处理记录
     */
    public int replayAll() {
        return replayBatchInternal(deadLetterRepository.findPending(1000));
    }

    private int replayBatchInternal(List<DeadLetterRecord> records) {
        if (records == null || records.isEmpty()) {
            return 0;
        }
        int success = 0;
        for (DeadLetterRecord r : records) {
            if (replayById(r.getId())) {
                success++;
            }
        }
        return success;
    }
}
