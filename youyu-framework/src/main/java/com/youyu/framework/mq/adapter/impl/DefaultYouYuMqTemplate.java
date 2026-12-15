package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.compensation.application.service.MessageCompensationService;
import com.youyu.framework.mq.compensation.domain.model.MessageCompensationRecord;
import com.youyu.framework.mq.compensation.domain.repository.MessageCompensationRepository;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.framework.mq.core.context.MqTraceSupport;
import com.youyu.framework.mq.core.exception.MqSendException;
import com.youyu.framework.mq.enhancer.DelayMessageDispatcher;
import com.youyu.framework.mq.enhancer.MessageConverter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * YouYuMqTemplate 默认实现。
 * <p>
 * 三个路由概念独立：
 * <ul>
 *   <li>{@code topic} — 一级分类</li>
 *   <li>{@code tag}   — 二级过滤（RocketMQ 原生 setTag；其他底层写 headers["__tag__"]）</li>
 *   <li>{@code key}   — 业务 Key（排查反查用，无唯一性）</li>
 * </ul>
 * <p>
 * 发送链路：
 * <ol>
 *   <li>注入 TraceId 到 headers</li>
 *   <li>Object → JSON（MessageConverter）</li>
 *   <li>有延时 → DelayMessageDispatcher（Redis ZSet）；无延时 → adapter.doSend()</li>
 *   <li>发送失败 → handleSendFailure（兜底写补偿表，topic/tag/key/delayMillis 全量落库）</li>
 * </ol>
 */
@Slf4j
public class DefaultYouYuMqTemplate implements YouYuMqTemplate {

    /** headers 里的 tag key — RocketMQ 原生有 tag，其他底层写这里让消费端应用层过滤 */
    public static final String HEADER_TAG = "__tag__";
    /** headers 里的 key — RocketMQ 原生有 keys，其他底层写这里当业务标识 */
    public static final String HEADER_KEY = "__key__";

    private final MqProducerAdapter adapter;
    private final MessageConverter converter;
    private final ObjectProvider<DelayMessageDispatcher> delayDispatcherProvider;
    private final ObjectProvider<MessageCompensationRepository> compensationRepoProvider;
    /**
     * 严格模式（{@code sendStrict}）需要补偿应用服务承担"预写落表 + 提交后发送"两步；
     * 用 ObjectProvider 惰性解析，避免模板与服务的构造期循环依赖
     * （服务构造需要模板，模板构造只持有 Provider 不立即解析）。
     */
    private final ObjectProvider<MessageCompensationService> compensationServiceProvider;
    /** 生产者服务名，落补偿记录时用于区分多服务共用一张表的情况 */
    private final String serviceName;
    /** 落补偿记录时的最大重试次数（来自 youyu.mq.compensation.max-retry-count） */
    private final int maxCompensationRetryCount;
    /**
     * 可选的指标注册中心：未装配 Actuator 时为 null，指标静默降级为不采集。
     * 指标口径：{@code mq.send.duration}（耗时，topic/result 标签）+ {@code mq.send.fail}（失败次数），
     * Prometheus 暴露为 {@code mq_send_duration_*} / {@code mq_send_fail_total}。
     */
    private final @Nullable MeterRegistry meterRegistry;

    public DefaultYouYuMqTemplate(MqProducerAdapter adapter,
                                   MessageConverter converter,
                                   ObjectProvider<DelayMessageDispatcher> delayDispatcherProvider,
                                   ObjectProvider<MessageCompensationRepository> compensationRepoProvider,
                                   ObjectProvider<MessageCompensationService> compensationServiceProvider,
                                   String serviceName,
                                   int maxCompensationRetryCount,
                                   @Nullable MeterRegistry meterRegistry) {
        this.adapter = adapter;
        this.converter = converter;
        this.delayDispatcherProvider = delayDispatcherProvider;
        this.compensationRepoProvider = compensationRepoProvider;
        this.compensationServiceProvider = compensationServiceProvider;
        this.serviceName = serviceName;
        this.maxCompensationRetryCount = maxCompensationRetryCount;
        this.meterRegistry = meterRegistry;
    }

    // ==================== 便捷方法 ====================

    @Override
    public void send(String topic, Object payload) {
        send(SendRequest.of(topic, payload));
    }

    @Override
    public void send(String topic, String tag, Object payload) {
        send(SendRequest.of(topic, tag, payload));
    }

    @Override
    public void sendWithKey(String topic, String tag, String key, Object payload) {
        send(SendRequest.of(topic, tag, key, payload));
    }

    @Override
    public void sendDelay(String topic, Object payload, long delayMillis) {
        send(SendRequest.delayed(topic, null, payload, delayMillis));
    }

    @Override
    public void sendDelay(String topic, String tag, Object payload, long delayMillis) {
        send(SendRequest.delayed(topic, tag, payload, delayMillis));
    }

    // ==================== 核心发送 ====================

    @Override
    public void send(SendRequest request) {
        doSend(request, true);
    }

    @Override
    public void sendWithoutCompensation(SendRequest request) {
        doSend(request, false);
    }

    private void doSend(SendRequest request, boolean compensateOnFailure) {
        Map<String, String> headers = MqTraceSupport.injectTraceId(request.headers());
        // tag / key 也塞进 headers —— 非 RocketMQ 底层（Kafka、Redis Stream）靠这里做应用层路由
        Map<String, String> enrichedHeaders = new HashMap<>(headers);
        if (request.tag() != null && !request.tag().isEmpty()) {
            enrichedHeaders.put(HEADER_TAG, request.tag());
        }
        if (request.key() != null && !request.key().isEmpty()) {
            enrichedHeaders.put(HEADER_KEY, request.key());
        }

        String messageId = UUID.randomUUID().toString().replace("-", "");
        String payloadJson = converter.toJson(request.payload());

        // 有延时 → 走 DelayMessageDispatcher（基于 Redis ZSet）
        if (request.delayMillis() > 0) {
            DelayMessageDispatcher dispatcher = delayDispatcherProvider.getIfAvailable();
            if (dispatcher != null) {
                Map<String, String> details = new HashMap<>();
                details.put("payload", payloadJson);
                details.put("__message_id__", messageId);
                details.putAll(enrichedHeaders); // headers 里已经包含 tag / key / TraceId
                try {
                    timedSend(request.topic(), () ->
                            dispatcher.dispatch(request.topic(), details, request.delayMillis()));
                    return;
                } catch (Exception e) {
                    // Redis 不可用等也要走补偿，否则延时消息会直接丢
                    if (!compensateOnFailure) {
                        throw new MqSendException("MQ补偿重发失败（延时）：topic=" + request.topic(), e);
                    }
                    handleSendFailure(new YouYuMqMessage.StringPayload(
                            messageId, request.topic(), enrichedHeaders, payloadJson),
                            request.tag(), request.key(), request.delayMillis(), e);
                    return;
                }
            }
            // 降级：没有 DelayMessageDispatcher（LogOnly 模式）→ 立即发送 + 打 WARN
            log.warn("DelayMessageDispatcher 未装配（可能是 LogOnly 模式），延时 {}ms 被忽略，立即发送",
                    request.delayMillis());
        }

        YouYuMqMessage.StringPayload message = new YouYuMqMessage.StringPayload(
                messageId, request.topic(), enrichedHeaders, payloadJson);
        try {
            timedSend(request.topic(), () -> adapter.doSend(message, request.tag(), request.key()));
        } catch (Exception e) {
            if (!compensateOnFailure) {
                // 补偿重发：失败必须抛出，让补偿任务按重试/退避推进原记录，而不是再落一条新记录
                throw new MqSendException("MQ补偿重发失败：topic=" + request.topic(), e);
            }
            handleSendFailure(message, request.tag(), request.key(), request.delayMillis(), e);
        }
    }

    @Override
    public CompletableFuture<Void> sendAsync(SendRequest request) {
        return CompletableFuture.runAsync(() -> send(request))
                .whenComplete((ignored, ex) -> {
                    if (ex != null) log.error("MQ异步发送失败，topic={}", request.topic(), ex);
                });
    }

    // ==================== 发送指标 ====================

    /**
     * 按 topic 缓存发送指标：topic 是代码里的常量，数量有界，
     * 缓存后每条消息只做一次 map 查找，不再重复构造 meter id + 查注册表。
     */
    private final Map<String, Timer> sendOkTimers = new ConcurrentHashMap<>();
    private final Map<String, Timer> sendFailTimers = new ConcurrentHashMap<>();
    private final Map<String, Counter> sendFailCounters = new ConcurrentHashMap<>();

    /**
     * 计时包装一次底层发送：成功/失败都记耗时，失败额外累加 {@code mq.send.fail}。
     * 未装配 MeterRegistry 时直接透传，零开销。
     */
    private void timedSend(String topic, Runnable sendAction) {
        if (meterRegistry == null) {
            sendAction.run();
            return;
        }
        long start = System.nanoTime();
        boolean success = false;
        try {
            sendAction.run();
            success = true;
        } finally {
            long elapsed = System.nanoTime() - start;
            try {
                recordSend(topic, success, elapsed);
            } catch (RuntimeException e) {
                log.warn("MQ 发送指标记录失败，topic={}", topic, e);
            }
        }
    }

    private void recordSend(String topic, boolean success, long elapsed) {
        var timers = success ? sendOkTimers : sendFailTimers;
        timers.computeIfAbsent(topic, t -> Timer.builder("mq.send.duration")
                .description("MQ 消息发送耗时")
                .tag("topic", t)
                .tag("result", success ? "ok" : "fail")
                .serviceLevelObjectives(sendSlo())
                .register(meterRegistry)).record(Duration.ofNanos(elapsed));
        if (!success) {
            sendFailCounters.computeIfAbsent(topic, t -> Counter.builder("mq.send.fail")
                    .description("MQ 消息发送失败次数（含落补偿表的消息）")
                    .tag("topic", t)
                    .register(meterRegistry)).increment();
        }
    }

    /** 发送耗时 SLO 桶：与消费侧完全一致，保证跨服务/实例 sum by (le) 后可算 P95 */
    private static Duration[] sendSlo() {
        return new Duration[]{
                Duration.ofMillis(10),
                Duration.ofMillis(25),
                Duration.ofMillis(50),
                Duration.ofMillis(100),
                Duration.ofMillis(200),
                Duration.ofMillis(500),
                Duration.ofSeconds(1)};
    }

    // ==================== 严格模式（事务内预写，提交后发送） ====================

    /**
     * 严格模式发送：两步都委托给 {@link MessageCompensationService}，
     * 本方法只负责调用前置校验与"当前事务"的锚定：
     * <ol>
     *   <li>校验存在活动事务（无事务 = 调用方式错误，直接抛 IllegalArgumentException）；</li>
     *   <li>生成 messageId + JSON 序列化（与普通发送同一套转换），委托 service 在当前事务内
     *       落预写记录（record_type=1，next_retry_time = now + 宽限期）；</li>
     *   <li>注册 {@code afterCommit} 钩子：提交后 CAS 抢占 → 发送 → 成功删记录 / 失败走补偿状态机。</li>
     * </ol>
     * 事务回滚时预写记录随事务一起消失，钩子根本不会注册，天然无幽灵消息。
     */
    @Override
    public void sendStrict(SendRequest request) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalArgumentException(
                    "sendStrict 必须在业务事务内调用（@Transactional）：预写记录要与业务变更同一事务落库");
        }
        MessageCompensationService compensationService = compensationServiceProvider.getIfAvailable();
        if (compensationService == null) {
            throw new IllegalStateException(
                    "sendStrict 需要 MQ 补偿机制（youyu.mq.compensation.enabled 默认 true，且需 DataSource + 补偿表）");
        }

        String messageId = UUID.randomUUID().toString().replace("-", "");
        String payloadJson = converter.toJson(request.payload());
        MessageCompensationRecord record = compensationService.prepareStrict(
                messageId, request.topic(), request.tag(), request.key(), payloadJson, request.delayMillis());

        // afterCommit 与业务代码同线程执行：此时 MDC 的 TraceId 仍在，消息可延续调用链追踪
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    compensationService.deliverStrict(record);
                } catch (RuntimeException e) {
                    // 预写已提交，保留给补偿任务，继续运行同一事务的其他提交回调。
                    log.error("MQ 提交后投递未完成，等待补偿，messageId={}", messageId, e);
                }
            }
        });
        log.debug("严格模式预写记录已落表，待事务提交后发送：messageId={}, topic={}, tag={}",
                messageId, request.topic(), request.tag());
    }

    /**
     * 发送失败兜底：写入补偿表（如果装配了 MessageCompensationRepository）。
     * <p>
     * 三个路由概念全量落库——topic / tag / key / delayMillis，补偿重发时原样保留。
     */
    private void handleSendFailure(YouYuMqMessage message, String tag, String key,
                                    long delayMillis, Exception e) {
        MessageCompensationRepository repo = compensationRepoProvider.getIfAvailable();
        if (repo != null) {
            try {
                String body = message instanceof YouYuMqMessage.StringPayload sp ? sp.payload() : "";
                MessageCompensationRecord record = MessageCompensationRecord.create(
                        message.messageId(), message.topic(), tag, key, body,
                        maxCompensationRetryCount, delayMillis);
                record.setServiceName(serviceName);
                repo.save(record);
                log.warn("MQ发送失败，已落补偿表：service={}, topic={}, tag={}, key={}, msgId={}, delayMillis={}",
                        serviceName, message.topic(), tag, key, message.messageId(), delayMillis);
                return;
            } catch (Exception re) {
                log.error("补偿表写入也失败", re);
            }
        }
        throw new MqSendException("MQ发送失败：topic=" + message.topic() + (tag != null ? ", tag=" + tag : ""), e);
    }
}
