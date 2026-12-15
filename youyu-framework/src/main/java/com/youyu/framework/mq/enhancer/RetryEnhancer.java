package com.youyu.framework.mq.enhancer;

import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;
import com.youyu.framework.mq.core.handler.ConsumeFailHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.HashMap;
import java.util.Map;

/**
 * 消费失败重试拦截器
 * <p>
 * 拦截链路：消费者收到消息 → 业务 Handler → try-catch → 本拦截器
 * <p>
 * 重试机制：投递到 ZSet 成功后由扫描器确认原消息，避免 RocketMQ/Redis Stream/Kafka 各自触发原生重试。
 * ZSet 轮询到期后重新投递到原 topic/tag，retryCount++。
 */
public class RetryEnhancer {

    private static final Logger log = LoggerFactory.getLogger(RetryEnhancer.class);

    private static final String HEADER_RETRY_COUNT = DelayMessageDispatcher.HEADER_RETRY_COUNT;
    private static final String HEADER_IS_RETRY = DelayMessageDispatcher.HEADER_IS_RETRY;

    private final ObjectProvider<DelayMessageDispatcher> dispatcherProvider;
    private final MqBacklogMetrics metrics;
    private final ObjectProvider<DeadLetterService> deadLetterServiceProvider;
    private final ObjectProvider<ConsumeFailHandler> failHandlerProvider;

    public RetryEnhancer(ObjectProvider<DelayMessageDispatcher> dispatcherProvider,
                         MqBacklogMetrics metrics,
                         ObjectProvider<DeadLetterService> deadLetterServiceProvider,
                         ObjectProvider<ConsumeFailHandler> failHandlerProvider) {
        this.dispatcherProvider = dispatcherProvider;
        this.metrics = metrics;
        this.deadLetterServiceProvider = deadLetterServiceProvider;
        this.failHandlerProvider = failHandlerProvider;
    }

    /** 返回 true 表示已可靠移交，扫描器可使用原始消费上下文确认。自定义处理器自行控制确认。 */
    public boolean handleConsumeFailure(YouYuMqMessage message, String group, Exception exception,
                                        MqMessageContext context, ConsumeFailStrategy strategy, RetryPolicy policy) {
        int retryCount = parseRetryCount(message);
        if (strategy != ConsumeFailStrategy.FAIL_HANDLE && policy.canRetry(retryCount)) {
            dispatchRetry(message, retryCount, policy);
            return true;
        }
        switch (strategy) {
            case RETRY_AND_DLQ -> {
                try {
                    DeadLetterService dlq = deadLetterServiceProvider.getIfAvailable();
                    if (dlq == null) {
                        throw new IllegalStateException("未装配死信服务，topic=" + message.topic(), exception);
                    }
                    dlq.save(message, group, exception, retryCount);
                } catch (RuntimeException failure) {
                    metrics.deadLetterSaveFailed();
                    throw failure;
                }
                return true;
            }
            case RETRY_AND_REJECT -> throw new IllegalStateException("重试耗尽，交给底层处理，topic=" + message.topic(), exception);
            case FAIL_HANDLE, RETRY_AND_HANDLE -> {
                ConsumeFailHandler handler = failHandlerProvider.getIfAvailable();
                if (handler == null) {
                    throw new IllegalStateException("未装配消费失败处理器，topic=" + message.topic(), exception);
                }
                handler.handle(message, exception, retryCount, context);
                return false;
            }
        }
        throw new IllegalStateException("未知消费失败策略：" + strategy);
    }

    private void dispatchRetry(YouYuMqMessage message, int retryCount, RetryPolicy policy) {
        long delayMs = policy.computeDelayMs(retryCount);
        int nextRetry = retryCount + 1;

        // 构造重试消息 headers
        Map<String, String> headers = new HashMap<>(message.headers() != null ? message.headers() : Map.of());
        headers.put(HEADER_IS_RETRY, "true");
        headers.put(HEADER_RETRY_COUNT, String.valueOf(nextRetry));

        // 构造消息详情（payload + headers 全塞进去）
        Map<String, String> details = new HashMap<>();
        details.put("payload", extractPayload(message));
        details.putAll(headers);

        DelayMessageDispatcher dispatcher = dispatcherProvider.getIfAvailable();
        if (dispatcher == null) {
            throw new IllegalStateException("未装配重试调度器，topic=" + message.topic());
        }
        dispatcher.dispatch(message.topic(), details, delayMs);
        log.warn("MQ消费失败，框架第 {} 次重试，topic={}, delay={}ms", nextRetry, message.topic(), delayMs);
    }

    private int parseRetryCount(YouYuMqMessage message) {
        if (message.headers() == null) return 0;
        String c = message.headers().get(HEADER_RETRY_COUNT);
        if (c == null || c.isBlank()) return 0;
        try { return Integer.parseInt(c); } catch (NumberFormatException e) { return 0; }
    }

    private String extractPayload(YouYuMqMessage message) {
        if (message instanceof YouYuMqMessage.StringPayload sp) return sp.payload();
        if (message instanceof YouYuMqMessage.BytesPayload bp) return new String(bp.payload());
        return "";
    }
}
