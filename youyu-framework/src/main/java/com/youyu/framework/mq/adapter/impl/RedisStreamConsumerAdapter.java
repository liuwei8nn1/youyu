package com.youyu.framework.mq.adapter.impl;

import com.youyu.framework.mq.adapter.MqConsumerAdapter;
import com.youyu.framework.mq.adapter.MqMessageListener;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.core.context.MqMessageContext;
import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;
import com.youyu.framework.mq.core.enums.MessageModel;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Redis Stream 消费者适配器（本地/开发环境替代 RocketMQ）。
 * <p>
 * 每个 topic 独立 Stream key（{@code yy:mq:stream:{topic}}），避免热点 topic 刷屏导致冷门 topic 饥饿。
 * <p>
 * tag 处理：Redis Stream 原生没有 tag 概念，adapter 把 tag 写进 Stream record 的 {@code __tag__} 字段，
 * 消费端收到后应用层过滤（下面 {@link #processOne} 里的 {@code expectedTag} 判断）。
 * 空 tag = 订阅该 topic 下所有 tag（跳过 tag 过滤）。
 * <p>
 * 关键设计：
 * <ul>
 *   <li><b>Poll 主消费</b>：XREADGROUP block 1s，有消息立即处理</li>
 *   <li><b>Pending 认领</b>：每 30s 扫所有已启动的 topic+group，认领超过 60s 的消息</li>
 *   <li><b>异常传播</b>：processOne 不吞异常；RETRY_AND_REJECT 策略抛异常 → 消息留在 Pending → 下次 Poll 重投</li>
 * </ul>
 */
@Slf4j
public class RedisStreamConsumerAdapter implements MqConsumerAdapter {

    /** Pending 认领超时：超过 60s 未被 ACK 就认领过来重投 */
    private static final long PENDING_CLAIM_TIMEOUT_MS = 60_000L;
    /** Pending 扫描周期 */
    private static final long PENDING_SCAN_INTERVAL_MS = 30_000L;
    /** 单次 Pending 列表扫描的最大条数（XPENDING count） */
    private static final long PENDING_SCAN_BATCH_SIZE = 1000L;

    private final StringRedisTemplate stringRedisTemplate;
    private final String applicationName;
    private final AtomicBoolean running = new AtomicBoolean(true);
    private final List<Thread> consumerThreads = new ArrayList<>();
    /** 启动时注册的全部 topic+tag+group（用于 Pending 扫描） */
    private final List<String> registeredGroups = new ArrayList<>();
    private final Map<String, MqMessageListener> listeners = new ConcurrentHashMap<>();
    /** Pending 扫描线程 */
    private Thread pendingScanner;

    public RedisStreamConsumerAdapter(StringRedisTemplate stringRedisTemplate, String applicationName) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.applicationName = applicationName != null ? applicationName : "youyu";
    }

    @Override
    public void start(String topic, String tag, String group, MqMessageListener listener,
                      int concurrency, MessageModel model, int batchSize) {
        String streamKey = RedisStreamProducerAdapter.streamKeyFor(topic);
        String fullGroup = applicationName + "_" + group;
        // key 拼上 tag：同一个 topic+group 可以注册不同 tag 的 consumer
        String subscriptionKey = topic + "|" + (tag != null ? tag : "") + "|" + fullGroup;

        listeners.put(subscriptionKey, listener);
        if (!registeredGroups.contains(subscriptionKey)) {
            registeredGroups.add(subscriptionKey);
        }

        ensureGroup(streamKey, fullGroup);

        // 启动 XREADGROUP 消费线程（每个 concurrency 一个虚拟线程）
        String expectedTag = tag != null ? tag : "";
        for (int i = 0; i < concurrency; i++) {
            String consumerName = fullGroup + "_" + i;
            Thread t = Thread.ofVirtual()
                    .name("mq-redis-consumer-" + topic + "-" + i)
                    .unstarted(() -> pollMessages(streamKey, fullGroup, consumerName, topic, expectedTag, batchSize));
            t.start();
            consumerThreads.add(t);
        }
        log.info("Redis Stream 消费者启动：topic={}, tag={}, streamKey={}, group={}, threads={}, batchSize={}",
                topic, tag, streamKey, fullGroup, concurrency, batchSize);

        // 第一次 start 时启动 Pending 扫描线程
        if (pendingScanner == null) {
            pendingScanner = Thread.ofVirtual()
                    .name("mq-redis-pending-scanner")
                    .unstarted(this::scanPendingLoop);
            pendingScanner.start();
        }
    }

    /**
     * 确保 consumer group 存在（幂等）。用 xGroupCreate(key, group, ReadOffset, mkStream=true)：
     * Stream 不存在时自动建空 Stream 再建组，避免 XREADGROUP 报 NOGROUP。
     */
    private void ensureGroup(String streamKey, String fullGroup) {
        try {
            stringRedisTemplate.execute((org.springframework.data.redis.core.RedisCallback<Object>) con -> {
                byte[] rawKey = streamKey.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                String result = con.streamCommands().xGroupCreate(
                        rawKey,
                        fullGroup,
                        org.springframework.data.redis.connection.stream.ReadOffset.from("0-0"),
                        true  // MKSTREAM
                );
                log.info("XGROUP CREATE 成功：streamKey={}, group={}, result={}", streamKey, fullGroup, result);
                return null;
            });
        } catch (Exception e) {
            // BUSYGROUP = group 已存在，正常情况，忽略。其他异常（含 NOGROUP）也由 Poll 循环兜底重试。
            log.debug("XGROUP CREATE 跳过：streamKey={}, group={}, err={}", streamKey, fullGroup, e.getMessage());
        }
    }

    /**
     * 主消费循环：XREADGROUP block 1s
     */
    private void pollMessages(String streamKey, String group, String consumerName,
                               String expectedTopic, String expectedTag, int batchSize) {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream().read(
                        Consumer.from(group, consumerName),
                        StreamReadOptions.empty()
                                .count(batchSize > 0 ? batchSize : 10)
                                .block(Duration.ofSeconds(1)),
                        // lastConsumed() = ">"（XREADGROUP 专用偏移）：读该 group 尚未分发的新消息。
                        // 注意：XREADGROUP 用 "0-0"（from("0-0")）是读**本 consumer 的 Pending**（已分发未 ACK），
                        // 用 "$"（latest()）则永远读不到新消息。这里必须用 lastConsumed()。
                        StreamOffset.create(streamKey, ReadOffset.lastConsumed())
                );

                if (records == null || records.isEmpty()) continue;

                if (batchSize > 0) {
                    // 批量消费：过滤后整批交给 onBatch（重试粒度=整批）
                    processBatch(records, group, expectedTopic, expectedTag);
                } else {
                    for (MapRecord<String, Object, Object> record : records) {
                        processOne(record, group, expectedTopic, expectedTag);
                    }
                }
            } catch (Exception e) {
                if (!running.get() || Thread.currentThread().isInterrupted()) {
                    Thread.currentThread().interrupt();
                    break;
                }
                // NOGROUP：Stream 或 group 被外部删除（如运维清 key / reset 连 Stream 一起删），
                // 重建 group 自恢复后 continue 立即重试 poll。
                if (e.getMessage() != null && e.getMessage().contains("NOGROUP")) {
                    log.warn("XREADGROUP 报 NOGROUP，重建 group 自恢复：streamKey={}, group={}", streamKey, group);
                    ensureGroup(streamKey, group);
                    continue;
                }
                log.error("Redis Stream poll 异常：streamKey={}", streamKey, e);
                try { Thread.sleep(1000); } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    /**
     * 判断 record 是否属于当前 consumer（topic + tag 都匹配）。
     * Redis Stream 的 stream key 按 topic 分，同 topic 下靠 record 的 {@code __tag__} 字段区分 tag，
     * 所以消费端要应用层过滤：不匹配的 record 直接 XACK 跳过（不是自己的消息）。
     */
    private boolean matches(MapRecord<String, Object, Object> record, String expectedTopic, String expectedTag) {
        Map<Object, Object> values = record.getValue();
        String actualTopic = (String) values.get(RedisStreamProducerAdapter.FIELD_TOPIC);
        if (!expectedTopic.equals(actualTopic)) return false;
        if (!expectedTag.isEmpty()) {
            String actualTag = (String) values.get(RedisStreamProducerAdapter.FIELD_TAG);
	        return expectedTag.equals(actualTag == null ? "" : actualTag);
        }
        return true;
    }

    /**
     * 解析 record → 框架消息。headers 里塞入 {@code __tag__}/{@code __key__}：
     * 框架重试链路 RetryEnhancer.dispatchRetry 只继承 message.headers()，拿不到独立字段 FIELD_TAG/FIELD_KEY，
     * 若不放进去，重试消息到期投递时 tag 丢失 → 被应用层 tag 过滤 ACK 丢弃（静默丢消息）。
     */
    private YouYuMqMessage buildMessage(MapRecord<String, Object, Object> record) {
        Map<Object, Object> values = record.getValue();
        String actualTopic = (String) values.get(RedisStreamProducerAdapter.FIELD_TOPIC);
        String payload = (String) values.get(RedisStreamProducerAdapter.FIELD_PAYLOAD);
        String msgId = (String) values.get(RedisStreamProducerAdapter.FIELD_MSG_ID);

        Map<String, String> headers = new HashMap<>();
        for (Map.Entry<Object, Object> e : values.entrySet()) {
            if (e.getKey() instanceof String k && k.startsWith("__h__:")) {
                headers.put(k.substring(6), String.valueOf(e.getValue()));
            }
        }
        headers.put(RedisStreamProducerAdapter.FIELD_TAG,
                (String) values.getOrDefault(RedisStreamProducerAdapter.FIELD_TAG, ""));
        headers.put(RedisStreamProducerAdapter.FIELD_KEY,
                (String) values.getOrDefault(RedisStreamProducerAdapter.FIELD_KEY, ""));

        return new YouYuMqMessage.StringPayload(msgId, actualTopic, headers, payload);
    }

    /**
     * 处理一条 record —— 不吞异常，让 RetryEnhancer 决定重试/DLQ/拒绝。
     * 异常 = 不 XACK → 消息留在 Pending → 下次 Poll 会重新消费。
     */
    private void processOne(MapRecord<String, Object, Object> record, String group,
                             String expectedTopic, String expectedTag) {
        if (!matches(record, expectedTopic, expectedTag)) {
            // 不是自己订阅的 topic/tag，ACK 跳过
            stringRedisTemplate.opsForStream()
                    .acknowledge(RedisStreamProducerAdapter.streamKeyFor(expectedTopic), group, record.getId());
            return;
        }

        YouYuMqMessage message = buildMessage(record);

        MqMessageListener listener = listeners.get(expectedTopic + "|" + expectedTag + "|" + group);
        if (listener == null) return;

        MqContextImpl ctx = new MqContextImpl(
                RedisStreamProducerAdapter.streamKeyFor(expectedTopic), record.getId(), group);
        // ⚠️ 不 try-catch：让 RETRY_AND_REJECT 的异常正常传播，消息留在 Pending
        listener.onMessage(message, ctx);
    }

    /**
     * 批量处理 —— 过滤出属于本 consumer 的 record，整批交给 onBatch。
     * <p>
     * 重试粒度 = 整批：业务 Handler 一次性处理整批，成功整批 ACK，失败整批重试
     * （Redis Stream 虽支持逐条 XACK，但为了和 RocketMQ 整批语义一致、并符合批量消费的天然语义，统一整批）。
     */
    private void processBatch(List<MapRecord<String, Object, Object>> records, String group,
                              String expectedTopic, String expectedTag) {
        String streamKey = RedisStreamProducerAdapter.streamKeyFor(expectedTopic);
        List<YouYuMqMessage> messages = new ArrayList<>();
        List<MqContextImpl> ctxs = new ArrayList<>();
        for (MapRecord<String, Object, Object> record : records) {
            if (!matches(record, expectedTopic, expectedTag)) {
                // 不匹配的（别的 tag），ACK 跳过
                stringRedisTemplate.opsForStream().acknowledge(streamKey, group, record.getId());
                continue;
            }
            messages.add(buildMessage(record));
            ctxs.add(new MqContextImpl(streamKey, record.getId(), group));
        }
        if (messages.isEmpty()) return;

        MqMessageListener listener = listeners.get(expectedTopic + "|" + expectedTag + "|" + group);
        if (listener == null) {
            // 没有 listener（不应发生），保守整批 ack 避免消息悬挂
            for (MqContextImpl ctx : ctxs) ctx.ack();
            return;
        }
        listener.onBatch(messages, new RedisStreamBatchContext(ctxs));
    }

    /**
     * Pending 扫描：每 30s 遍历所有已启动的 subscription（topic+tag+group），认领超时消息。
     */
    private void scanPendingLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                Thread.sleep(PENDING_SCAN_INTERVAL_MS);
                if (!running.get()) break;

                synchronized (registeredGroups) {
                    for (String key : registeredGroups) {
                        // key 格式：topic|tag|fullGroup
                        String[] parts = key.split("\\|", 3);
                        String topic = parts[0];
                        String group = parts[2];
                        String streamKey = RedisStreamProducerAdapter.streamKeyFor(topic);
                        claimPendingMessages(streamKey, group);
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Pending 扫描异常", e);
            }
        }
    }

    private void claimPendingMessages(String streamKey, String group) {
        try {
            // 列出该 group 的 Pending 消息（未 ACK），手动过滤出 idle 超过 minIdleTime 的
            PendingMessages pendingMessages = stringRedisTemplate.opsForStream()
                    .pending(streamKey, group, Range.unbounded(), PENDING_SCAN_BATCH_SIZE);
            if (pendingMessages == null || pendingMessages.isEmpty()) return;

            Duration minIdle = Duration.ofMillis(PENDING_CLAIM_TIMEOUT_MS);
            List<RecordId> expiredIds = new ArrayList<>();
            for (PendingMessage pm : pendingMessages) {
                Duration elapsed = pm.getElapsedTimeSinceLastDelivery();
                if (elapsed != null && elapsed.compareTo(minIdle) >= 0) {
                    expiredIds.add(pm.getId());
                }
            }
            // ⚠️ 关键：没有任何 idle 超时的消息就直接跳过，不能把空 ids 传给底层 XCLAIM，
            // 否则 Redisson 的 xClaim 会对空 ids 做 Assert.notEmpty，
            // 抛 "Ids collection must not be empty!"（此前每 30s 刷一次 WARN 的根因）。
            if (expiredIds.isEmpty()) return;

            List<MapRecord<String, Object, Object>> claimed = stringRedisTemplate.opsForStream()
                    .claim(streamKey, group, "pending-scanner", minIdle,
                            expiredIds.toArray(new RecordId[0]));
            if (claimed == null || claimed.isEmpty()) return;

            for (MapRecord<String, Object, Object> record : claimed) {
                String topic = (String) record.getValue().get(RedisStreamProducerAdapter.FIELD_TOPIC);
                if (topic != null && listeners.containsKey(topic + "||" + group)) {
                    // 空 tag 的 listener（最广匹配），直接用
                    log.info("Pending 认领重投：streamKey={}, group={}, recordId={}", streamKey, group, record.getId());
                    processOne(record, group, topic, "");
                } else {
                    stringRedisTemplate.opsForStream().acknowledge(streamKey, group, record.getId());
                }
            }
        } catch (Exception e) {
            log.warn("Pending 认领异常：streamKey={}, group={}", streamKey, group, e);
        }
    }

    // ==================== MqConsumerAdapter 接口实现 ====================

    @Override
    public void ack(String topic, String group, String messageId) {
        if (group == null) {
            // RetryEnhancer.dispatchRetry 调 ackSourceMessage 时拿不到 group
            return;
        }
        String streamKey = RedisStreamProducerAdapter.streamKeyFor(topic);
        String fullGroup = applicationName + "_" + group;
        stringRedisTemplate.opsForStream().acknowledge(streamKey, fullGroup, messageId);
    }

    @Override
    public void nack(String topic, String group, String messageId) {
        // Redis Stream 没有原生 NACK，消息留在 Pending 里等待认领
    }

    @Override
    public MqBackend backend() {
        return MqBackend.REDIS_STREAM;
    }

    @Override
    @PreDestroy
    public void stop() {
        running.set(false);
        for (Thread t : consumerThreads) {
            t.interrupt();
        }
        if (pendingScanner != null) {
            pendingScanner.interrupt();
        }
    }

    /** Redis Stream 内部 Context：持有 streamKey + RecordId + Group，ack() 时调 XACK */
    private class MqContextImpl implements MqMessageContext {
        private final String streamKey;
        private final RecordId recordId;
        private final String group;
        MqContextImpl(String streamKey, RecordId recordId, String group) {
            this.streamKey = streamKey;
            this.recordId = recordId;
            this.group = group;
        }
        @Override 
        public void ack() {
            stringRedisTemplate.opsForStream().acknowledge(streamKey, group, recordId);
        }
        @Override
        public void nack() {
            /* Redis 不原生支持，消息自然留在 Pending */
        }
        @Override
        public void writeToDlq(Exception ex) {
            /* 交给上层 RetryEnhancer + DeadLetterService */
        }
        @Override
        public ConsumeFailStrategy failStrategy() {
            return null;
        }
        @Override
        public YouYuMqMessage originalMessage() {
            return null;
        }
    }

    /**
     * Redis Stream 批量 Context：每条消息能独立 XACK（Redis Stream 支持逐条 ack）。
     * <p>
     * 批量消费的重试粒度仍是「整批」（失败整批重试，见 {@link #processBatch}）；
     * 这里的逐条 ack 只是"整批成功时把每条都 XACK"的底层手段。
     */
    private class RedisStreamBatchContext implements MqMessageListener.BatchContext {
        private final List<MqContextImpl> ctxs;
        RedisStreamBatchContext(List<MqContextImpl> ctxs) { this.ctxs = ctxs; }
        @Override public MqMessageContext nth(int index) {
            return index < ctxs.size() ? ctxs.get(index) : null;
        }
        @Override public void ackAll() {
            for (MqContextImpl ctx : ctxs) ctx.ack();
        }
    }
}
