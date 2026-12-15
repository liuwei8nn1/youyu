package com.youyu.framework.mq.enhancer;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.MqBackend;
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
 * 重试机制：投递到 ZSet 后**立即 ACK 原消息**，避免 RocketMQ/Redis Stream/Kafka 各自触发原生重试。
 * ZSet 轮询到期后重新投递到原 topic/group，retryCount++。
 */
public class RetryEnhancer {

    private static final Logger log = LoggerFactory.getLogger(RetryEnhancer.class);

    private static final String HEADER_RETRY_COUNT = DelayMessageDispatcher.HEADER_RETRY_COUNT;
    private static final String HEADER_IS_RETRY = DelayMessageDispatcher.HEADER_IS_RETRY;

    private final ObjectProvider<DelayMessageDispatcher> dispatcherProvider;
    private final YouYuMqProperties properties;
    private final ObjectProvider<DeadLetterService> deadLetterServiceProvider;
    private final ObjectProvider<ConsumeFailHandler> failHandlerProvider;

    public RetryEnhancer(ObjectProvider<DelayMessageDispatcher> dispatcherProvider,
                         YouYuMqProperties properties,
                         ObjectProvider<DeadLetterService> deadLetterServiceProvider,
                         ObjectProvider<ConsumeFailHandler> failHandlerProvider) {
        this.dispatcherProvider = dispatcherProvider;
        this.properties = properties;
        this.deadLetterServiceProvider = deadLetterServiceProvider;
        this.failHandlerProvider = failHandlerProvider;
    }

    /**
     * 统一处理消费失败
     *
     * @param message 原始消息
     * @param exception 业务 Handler 抛出的异常
     * @param context 消费上下文（手动 ack/nack/写DLQ）
     * @param strategy 当前消费者配置的失败策略
     * @param retryPolicy 当前消费者配置的重试策略
     * @param consumerAdapter 当前底层消费者（用于 ACK 原消息）
     */
    public void handleConsumeFailure(YouYuMqMessage message,
                                     Exception exception,
                                     MqMessageContext context,
                                     ConsumeFailStrategy strategy,
                                     RetryPolicy retryPolicy,
                                     MqConsumerAdapter consumerAdapter) {

        // 从 headers 中解析 retryCount（已重试次数）
        int retryCount = parseRetryCount(message);

        switch (strategy) {
            case RETRY_AND_DLQ -> handleRetryAndDlq(message, exception, context, retryCount, retryPolicy, consumerAdapter);
            case RETRY_AND_HANDLE -> handleRetryAndHandle(message, exception, context, retryCount, retryPolicy, consumerAdapter);
            case RETRY_AND_REJECT -> handleRetryAndReject(message, exception, context, retryCount, retryPolicy, consumerAdapter);
            case FAIL_HANDLE -> handleFailOnly(message, exception, context);
        }
    }

    /** 重试 → 耗尽后进死信表 → ACK */
    private void handleRetryAndDlq(YouYuMqMessage message, Exception exception,
                                    MqMessageContext context, int retryCount, RetryPolicy policy,
                                    MqConsumerAdapter adapter) {
        if (policy.canRetry(retryCount)) {
            dispatchRetry(message, retryCount, policy, adapter);
        } else {
            // 写死信表：save 失败会向上抛异常，跳过下面的 ACK，
            // 让底层（RocketMQ RECONSUME_LATER / Redis Stream）原生重试，消息不丢。
            DeadLetterService dlq = deadLetterServiceProvider.getIfAvailable();
            if (dlq != null) {
                dlq.save(message, exception, retryCount);
            } else {
                log.warn("DeadLetterService 未装配，消息无法入 DLQ：topic={}, msgId={}", message.topic(), message.messageId());
            }
            context.ack();
        }
    }

    /** 重试 → 耗尽后交给 ConsumeFailHandler → ACK */
    private void handleRetryAndHandle(YouYuMqMessage message, Exception exception,
                                       MqMessageContext context, int retryCount, RetryPolicy policy,
                                       MqConsumerAdapter adapter) {
        if (policy.canRetry(retryCount)) {
            dispatchRetry(message, retryCount, policy, adapter);
        } else {
            ConsumeFailHandler handler = failHandlerProvider.getIfAvailable();
            if (handler != null) {
                handler.handle(message, exception, retryCount, context);
            } else {
                log.warn("ConsumeFailHandler 未装配，消息失败仅打日志：topic={}", message.topic());
                context.ack();
            }
        }
    }

    /** 重试 → 耗尽后 throw（交给底层原生处理） */
    private void handleRetryAndReject(YouYuMqMessage message, Exception exception,
                                       MqMessageContext context, int retryCount, RetryPolicy policy,
                                       MqConsumerAdapter adapter) {
        if (policy.canRetry(retryCount)) {
            dispatchRetry(message, retryCount, policy, adapter);
        } else {
            throw new RuntimeException("消费失败重试耗尽，交给底层原生处理：topic=" + message.topic(), exception);
        }
    }

    /** 不重试，直接交给 ConsumeFailHandler */
    private void handleFailOnly(YouYuMqMessage message, Exception exception, MqMessageContext context) {
        ConsumeFailHandler handler = failHandlerProvider.getIfAvailable();
        if (handler != null) {
            handler.handle(message, exception, 0, context);
        } else {
            log.warn("FAIL_HANDLE 策略但无 ConsumeFailHandler，仅 ACK：topic={}", message.topic());
            context.ack();
        }
    }

    /**
     * 投递到 ZSet 重试队列 + ACK 原消息
     */
    private void dispatchRetry(YouYuMqMessage message, int retryCount, RetryPolicy policy, MqConsumerAdapter adapter) {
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

        // 投递到 ZSet —— 优先从 adapter 拿 backend，拿不到兜底用 ROCKETMQ
        DelayMessageDispatcher dispatcher = dispatcherProvider.getIfAvailable();
        if (dispatcher == null) {
            // LogOnly 模式下没有 Redis → 框架重试不可用，降级为直接 ACK 原消息
            // （LogOnly 本就是纯日志模式，业务 Handler 跑不通说明业务代码有 bug，重试也没用）
            log.warn("[MQ-LogOnly] DelayMessageDispatcher 未装配，框架重试不可用，直接 ACK 原消息；topic={}, retryCount={}",
                    message.topic(), nextRetry);
            ackSourceMessage(adapter, message);
            return;
        }
        MqBackend backend = (adapter != null) ? adapter.backend() : MqBackend.ROCKETMQ;
        dispatcher.dispatch(backend, message.topic(), details, delayMs);

        // ACK 原消息 —— ⚠️ 关键顺序：先 dispatch（ZSet 入队成功）再 ACK
        // 这样如果 ACK 失败，消息留在底层队列（Redis Stream Pending / RocketMQ 本身），不会丢
        ackSourceMessage(adapter, message);

        log.warn("MQ消费失败，框架第 {} 次重试，topic={}, delay={}ms", nextRetry, message.topic(), delayMs);
    }

    /**
     * ACK 原消息（消费失败后框架已经接管重试，告诉底层不用自己重试了）。
     * 失败不重试：重试消息已经入 ZSet，原消息丢了没关系。
     */
    private void ackSourceMessage(MqConsumerAdapter adapter, YouYuMqMessage message) {
        try {
            if (adapter != null) {
                adapter.ack(message.topic(), null, message.messageId());
            }
        } catch (Exception e) {
            log.warn("ACK 原消息失败（不影响重试投递）：topic={}, msgId={}", message.topic(), message.messageId(), e);
        }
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
