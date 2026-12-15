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
 * 消费端收到后应用层过滤（按消费组和实际标签路由）。
 * 空 tag = 订阅该 topic 下所有 tag（跳过 tag 过滤）。
 * <p>
 * 关键设计：
 * <ul>
 *   <li><b>Poll 主消费</b>：XREADGROUP block 1s，有消息立即处理</li>
 *   <li><b>Pending 认领</b>：每 30s 扫所有已启动的 topic+group，认领超过 60s 的消息</li>
 *   <li><b>异常传播</b>：RETRY_AND_REJECT 策略抛异常 → 消息留在 Pending → 下次 Poll 重投</li>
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
    record StreamGroup(String topic, String group) {}
    private record Subscription(MqMessageListener listener, int batchSize) {}
    private final Map<StreamGroup, Map<String, Subscription>> subscriptions = new ConcurrentHashMap<>();
    /** 每组每轮一页，避免长时间未确认的记录挡住后续消息。仅扫描线程访问。 */
    private final Map<StreamGroup, String> pendingCursors = new HashMap<>();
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
        StreamGroup route = new StreamGroup(topic, fullGroup);
        subscriptions.computeIfAbsent(route, ignored -> new ConcurrentHashMap<>())
                .put(tag == null ? "" : tag, new Subscription(listener, batchSize));

        ensureGroup(streamKey, fullGroup);

        // 启动 XREADGROUP 消费线程（每个 concurrency 一个虚拟线程）
        for (int i = 0; i < concurrency; i++) {
            String consumerName = fullGroup + "_" + consumerThreads.size();
            Thread t = Thread.ofVirtual()
                    .name("mq-redis-consumer-" + topic + "-" + i)
                    .unstarted(() -> pollMessages(streamKey, route, consumerName, batchSize));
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
    private void pollMessages(String streamKey, StreamGroup route, String consumerName, int batchSize) {
        String group = route.group();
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

                routeRecords(route, records);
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

    /** XREADGROUP 和 XCLAIM 共用同一订阅表。精确标签优先，空标签兜底。 */
    private void routeRecords(StreamGroup route, List<MapRecord<String, Object, Object>> records) {
        var byTag = subscriptions.get(route);
        String stream = RedisStreamProducerAdapter.streamKeyFor(route.topic());
        Map<Subscription, List<MapRecord<String, Object, Object>>> batches = new HashMap<>();
        for (var record : records) {
            var fields = record.getValue();
            String tag = (String) fields.getOrDefault(RedisStreamProducerAdapter.FIELD_TAG, "");
            Subscription subscription = byTag.getOrDefault(tag, byTag.get(""));
            if (subscription == null || !route.topic().equals(fields.get(RedisStreamProducerAdapter.FIELD_TOPIC))) {
                log.warn("未匹配 Redis Stream 订阅，保留 Pending，topic={}, group={}, recordId={}",
                        route.topic(), route.group(), record.getId());
                continue;
            }
            batches.computeIfAbsent(subscription, ignored -> new ArrayList<>()).add(record);
        }
        batches.forEach((subscription, batch) -> {
            int size = Math.max(1, subscription.batchSize());
            for (int i = 0; i < batch.size(); i += size) {
                var chunk = batch.subList(i, Math.min(i + size, batch.size()));
                try {
                    var listener = subscription.listener();
                    if (subscription.batchSize() > 0) {
                        var contexts = chunk.stream().map(r -> new MqContextImpl(stream, r.getId(), route.group())).toList();
                        listener.onBatch(chunk.stream().map(this::buildMessage).toList(), new RedisStreamBatchContext(contexts));
                    } else {
                        var record = chunk.getFirst();
                        listener.onMessage(buildMessage(record), new MqContextImpl(stream, record.getId(), route.group()));
                    }
                } catch (Exception e) {
                    // 当前批次不确认，继续处理后续消息，避免首条失败拖住整页 Pending。
                    log.warn("Redis Stream 消费失败，等待认领，topic={}, group={}, recordId={}",
                            route.topic(), route.group(), chunk.getFirst().getId(), e);
                }
            }
        });
    }

    /** 每个 topic + group 只扫描一次。 */
    private void scanPendingLoop() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                Thread.sleep(PENDING_SCAN_INTERVAL_MS);
                if (!running.get()) break;

                subscriptions.keySet().forEach(this::claimPendingMessages);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.error("Pending 扫描异常", e);
            }
        }
    }

    void claimPendingMessages(StreamGroup route) {
        String streamKey = RedisStreamProducerAdapter.streamKeyFor(route.topic());
        String group = route.group();
        try {
            String lastId = pendingCursors.remove(route);
            Range<String> range = lastId == null ? Range.unbounded()
                    : Range.rightUnbounded(Range.Bound.exclusive(lastId));
            PendingMessages pendingMessages = stringRedisTemplate.opsForStream()
                    .pending(streamKey, group, range, PENDING_SCAN_BATCH_SIZE);
            if (pendingMessages == null || pendingMessages.isEmpty()) return;
            if (pendingMessages.size() == PENDING_SCAN_BATCH_SIZE) {
                pendingCursors.put(route, pendingMessages.get(pendingMessages.size() - 1).getId().getValue());
            }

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

            routeRecords(route, claimed);
        } catch (Exception e) {
            log.warn("Pending 认领异常：streamKey={}, group={}", streamKey, group, e);
        }
    }

    // ==================== MqConsumerAdapter 接口实现 ====================

    @Override
    public void ack(String topic, String group, String messageId) {
        if (group == null) {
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
     * 批量消费的重试粒度仍是「整批」（失败整批重试）；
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
