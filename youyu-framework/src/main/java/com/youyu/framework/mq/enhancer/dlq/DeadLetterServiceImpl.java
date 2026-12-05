package com.youyu.framework.mq.enhancer.dlq;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.adapter.impl.DefaultYouYuMqTemplate;
import com.youyu.framework.mq.core.MqBackend;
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
 */
@Slf4j
public class DeadLetterServiceImpl implements DeadLetterService {

    private final DeadLetterRepository deadLetterRepository;
    private final JsonMapper objectMapper;
    private final YouYuMqProperties properties;
    /** 消费者服务名，落库时用于区分多个服务共用一张死信表的情况 */
    private final String serviceName;

    /** headers 中保存 consumerGroup 的 key */
    public static final String HEADER_CONSUMER_GROUP = "__consumer_group";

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
    public void save(YouYuMqMessage message, Exception exception, int finalRetryCount) {
        try {
            DeadLetterRecord record = DeadLetterRecord.create();
            record.setMessageId(message.messageId());
            record.setServiceName(serviceName);
            record.setTopic(message.topic());
            record.setTag(extractHeader(message, DefaultYouYuMqTemplate.HEADER_TAG));
            record.setMessageKey(extractHeader(message, DefaultYouYuMqTemplate.HEADER_KEY));
            record.setConsumerGroup(extractConsumerGroup(message));
            record.setPayload(extractPayload(message));
            record.setHeadersJson(serializeHeaders(message.headers()));
            record.setFinalRetryCount(finalRetryCount);
            record.setLastErrorMessage(truncate(exception == null ? "未知异常" : exception.getMessage(), 1500));
            record.setErrorStackTrace(truncate(extractStackTrace(exception),
                    properties.getDlq().getMaxStackTraceLength()));
            record.setMqBackend(properties.getBackend().name());

            deadLetterRepository.save(record);
            log.info("[DLQ] 已记录死信: messageId={}, topic={}, retryCount={}",
                    message.messageId(), message.topic(), finalRetryCount);
        } catch (Exception dbEx) {
            // 保存失败只打日志，不能影响重试链最终返回
            log.error("[DLQ] 保存死信记录失败: messageId={}, topic={}, reason={}",
                    message.messageId(), message.topic(), dbEx.getMessage(), dbEx);
        }
    }

    // ==================== 内部工具 ====================

    private String extractConsumerGroup(YouYuMqMessage message) {
        String cg = extractHeader(message, HEADER_CONSUMER_GROUP);
        return cg != null ? cg : "unknown";
    }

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
