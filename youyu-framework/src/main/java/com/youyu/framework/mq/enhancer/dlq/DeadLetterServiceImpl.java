package com.youyu.framework.mq.enhancer.dlq;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.adapter.impl.DefaultYouYuMqTemplate;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.enhancer.DeadLetterService;
import lombok.extern.slf4j.Slf4j;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Map;

/**
 * 死信服务实现
 * <p>
 * 将 {@link YouYuMqMessage} 转换为 {@link DeadLetterRecord} 并持久化。
 * 同时承载「消费重试耗尽死信」与「投递失败快照」两类记录，用 {@code sourceType} 区分。
 */
@Slf4j
public class DeadLetterServiceImpl implements DeadLetterService {

    private final DeadLetterRepository deadLetterRepository;
    private final JsonMapper objectMapper;
    private final YouYuMqProperties properties;
    /** 消费者服务名，落库时用于区分多个服务共用一张死信表的情况 */
    private final String serviceName;

    public DeadLetterServiceImpl(DeadLetterRepository deadLetterRepository,
                                 JsonMapper objectMapper,
                                 YouYuMqProperties properties,
                                 String serviceName) {
        this.deadLetterRepository = deadLetterRepository;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.serviceName = serviceName;
    }

    @Override
    public void save(YouYuMqMessage message, String group, Exception exception, int finalRetryCount) {
        doSave(message.messageId(), message.topic(),
                extractHeader(message, DefaultYouYuMqTemplate.HEADER_TAG),
                extractHeader(message, DefaultYouYuMqTemplate.HEADER_KEY),
                group,
                extractPayload(message),
                message.headers(),
                finalRetryCount,
                exception,
                DeadLetterRecord.SOURCE_CONSUME);
    }

    @Override
    public Long saveDeliveryFailure(String messageId, String topic, String tag, String key,
                                    String payload, Map<String, String> headers, Exception exception) {
        return doSave(messageId, topic, tag, key, "", payload, headers, null, exception,
                DeadLetterRecord.SOURCE_DELIVERY);
    }

    @Override
    public void delete(Long id) {
        if (id == null) {
            return;
        }
        deadLetterRepository.deleteById(id, serviceName);
    }

    private Long doSave(String messageId, String topic, String tag, String key, String group,
                        String payload, Map<String, String> headers, Integer finalRetryCount,
                        Exception exception, String sourceType) {
        DeadLetterRecord record = DeadLetterRecord.create();
        record.setMessageId(messageId);
        record.setServiceName(serviceName);
        record.setTopic(topic);
        record.setTag(tag);
        record.setMessageKey(key);
        record.setConsumerGroup(group);
        record.setPayload(payload);
        record.setHeadersJson(serializeHeaders(headers));
        record.setFinalRetryCount(finalRetryCount);
        record.setLastErrorMessage(truncate(exception == null ? "未知异常" : exception.getMessage(), 1500));
        record.setErrorStackTrace(truncate(extractStackTrace(exception),
                properties.getDlq().getMaxStackTraceLength()));
        record.setMqBackend(properties.getBackend().name());
        record.setSourceType(sourceType);

        // 写库失败必须向上抛：RetryEnhancer 据此不 ACK 原消息，投递调度据此下次失败再试，
        // 否则会出现「死信没落库 + 原消息已被 ACK / 投递失败快照缺失」的双丢。
        Long id = deadLetterRepository.save(record);
        log.info("[DLQ] 已记录死信: id={}, sourceType={}, messageId={}, topic={}, retryCount={}",
                id, sourceType, messageId, topic, finalRetryCount);
        return id;
    }

    // ==================== 内部工具 ====================

    /** 从 headers 取字段，拿不到返回 null */
    private String extractHeader(YouYuMqMessage message, String key) {
        if (message.headers() == null) {
            return null;
        }
        String value = message.headers().get(key);
        return value == null || value.isBlank() ? null : value;
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) {
            return sp.payload();
        }
        if (message instanceof YouYuMqMessage.BytesPayload bp) {
            return new String(bp.payload());
        }
        return null;
    }

    private String serializeHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(headers);
        } catch (JacksonException e) {
            log.warn("[DLQ] headers 序列化失败: {}", e.getMessage());
            return null;
        }
    }

    private String extractStackTrace(Throwable t) {
        if (t == null) {
            return "";
        }
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        return sw.toString();
    }

    private String truncate(String s, int maxLen) {
        if (s == null) return null;
        if (s.length() <= maxLen) return s;
        // 后缀也算进长度，保证截断后总长 ≤ maxLen，不超数据库列容量
        String suffix = "...(truncated)";
        return s.substring(0, Math.max(0, maxLen - suffix.length())) + suffix;
    }
}
