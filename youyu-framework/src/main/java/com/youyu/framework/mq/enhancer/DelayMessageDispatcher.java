package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
import com.youyu.framework.mq.metrics.MqBacklogMetrics;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * 延时消息调度器（ZSet + Hash + 虚拟线程轮询）
 * <p>
 * 同时被两种场景复用：
 * 1. sendDelay 发送的延时消息
 * 2. RetryEnhancer 投递的消费失败重试消息
 * <p>
 * 多 topic / 多 backend 各自独立 ZSet，一个调度器实例统一轮询所有活跃 topic。
 * <p>
 * 批量读写使用 Pipeline。
 * <p>
 * activeKeys 同时维护：
 * - 内存 ConcurrentHashMap.newKeySet()（零成本判断是否活跃，dispatch 时命中跳过 Redis SET SADD）
 * - Redis SET 持久化（防服务重启丢活跃状态，key: yy:mq:active_keys:{backend}）
 */
public class DelayMessageDispatcher implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(DelayMessageDispatcher.class);

    /** 内部特殊 headers：标记这是一条重试消息 */
    public static final String HEADER_IS_RETRY = "__mq_is_retry";
    /** 内部特殊 headers：重试次数 */
    public static final String HEADER_RETRY_COUNT = "__mq_retry_count";
    /** 内部特殊 headers：原始 messageId */
    public static final String HEADER_ORIGINAL_MESSAGE_ID = "__mq_original_msg_id";
    /** Hash 内部字段：投递失败累计次数（用于指数退避与阈值落库） */
    static final String HEADER_SEND_FAIL_COUNT = "__send_fail_count__";
    /** Hash 内部字段：投递失败快照已落库的死信记录 id（投递成功后物理删除） */
    static final String HEADER_DLQ_RECORD_ID = "__dlq_record_id__";

    private final StringRedisTemplate stringRedisTemplate;
    private final DistributedLock distributedLock;
    private final YouYuMqProperties properties;
    private final MqBackend backend;
    private final MqBacklogMetrics metrics;
    private final ObjectProvider<MqProducerAdapter> producerAdapterProvider;
    private final ObjectProvider<DeadLetterService> deadLetterServiceProvider;

    /** Redis SET 持久化活跃 ZSet key 的集合 key */
    private final String activeKeysSetKey;

    /** topic → 投递函数（到期后调用）。dispatch() 首次调用时自动注册，也可手动 registerDeliverer 覆盖 */
    private final Map<String, BiConsumer<Map<String, String>, String>> delivererRegistry = new ConcurrentHashMap<>();

    /** 活跃的 ZSet key 集合，轮询线程定期扫描（内存，零成本判断） */
    private final Set<String> activeKeys = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean running = new AtomicBoolean(true);
    private Thread dispatcherThread;

    public DelayMessageDispatcher(StringRedisTemplate stringRedisTemplate,
                                   DistributedLock distributedLock,
                                   YouYuMqProperties properties,
                                   ObjectProvider<MqProducerAdapter> producerAdapterProvider,
                                   MqBacklogMetrics metrics,
                                   ObjectProvider<DeadLetterService> deadLetterServiceProvider) {
        this.metrics = metrics;
        this.stringRedisTemplate = stringRedisTemplate;
        this.distributedLock = distributedLock;
        this.properties = properties;
        this.backend = properties.getBackend();
        this.producerAdapterProvider = producerAdapterProvider;
        this.deadLetterServiceProvider = deadLetterServiceProvider;
        this.activeKeysSetKey = RedisKeys.MQ_PREFIX + ":active_keys:" + backend.name().toLowerCase();
    }

    /** 恢复队列和投递器后启动轮询。 */
    @PostConstruct
    public void recoverActiveKeys() {
        // 1. 从持久化 SET 恢复
        Set<String> fromSet = stringRedisTemplate.opsForSet().members(activeKeysSetKey);
        if (fromSet != null) activeKeys.addAll(fromSet);

        // 2. 兜底：扫 Redis 里所有 yy:mq:delayed:{backend}:* 的 ZSET（防止 SET 丢了但 ZSET 还在）
        // ⚠️ 必须用 TYPE 过滤：Hash（delayed message）和 Lock key 也嵌套在 delayed 前缀下
        // （yy:mq:delayed:{backend}:{topic}:msg:{id} / ...:lock），SCAN pattern 会一并匹配，
        // 若不加过滤，processExpired 对这些非 ZSet key 做 ZRANGEBYSCORE 会 WRONGTYPE 疯狂刷屏。
        String pattern = RedisKeys.calcMqDelayedKey(backend.name().toLowerCase(), "*");
        try (Cursor<String> cursor = stringRedisTemplate.scan(
                ScanOptions.scanOptions().match(pattern).count(1000).build())) {
            while (cursor.hasNext()) {
                String key = cursor.next();
                if (stringRedisTemplate.type(key) != org.springframework.data.redis.connection.DataType.ZSET) {
                    continue;
                }
                activeKeys.add(key);
                registerDelivererFromZsetKey(key);
            }
        }

        // 3. 从 SET 恢复的那些也注册 deliverer（SET 里有但 SCAN 没扫到的边缘情况）
        if (fromSet != null) {
            for (String zsetKey : fromSet) {
                registerDelivererFromZsetKey(zsetKey);
            }
        }

        log.info("DelayMessageDispatcher 启动恢复：backend={}, activeKeys={}, deliverers={}",
                backend, activeKeys.size(), delivererRegistry.size());

        // 恢复 + 投递器注册完成后才启动轮询，避免轮询在 deliverer 就绪前误清到期消息
        startDispatcher();
    }

    /**
     * 从 zsetKey 反推 topic 并自动注册 deliverer。
     * <p>
     * zsetKey 格式：{@link RedisKeys#calcMqDelayedKey} 返回的前缀 + topic
     * topic 里可以包含 :（比如 "order_timeout:cancel"），suffix 精确匹配后 substring 取剩余。
     */
    private void registerDelivererFromZsetKey(String zsetKey) {
        if (delivererRegistry.containsKey(zsetKey)) return; // 已有就不重复注册
        String backendStr = backend.name().toLowerCase();
        String prefix = RedisKeys.calcMqDelayedKey(backendStr, "");
        if (zsetKey.startsWith(prefix)) {
            String topic = zsetKey.substring(prefix.length());
            delivererRegistry.put(zsetKey, buildAutoDeliverer(topic));
        } else {
            log.warn("zsetKey 格式不符合预期，无法自动注册 deliverer：{}", zsetKey);
        }
    }

    /**
     * 从 zsetKey 精确解析 topic。
     * <p>
     * key 结构：yy:mq:delayed:{backend}:{topic}（topic 里可能含冒号，不能简单 split）。
     * 用 prefix 精确匹配后 substring，backend 是当前实例已知值。
     */
    private String parseTopic(String zsetKey) {
        String prefix = RedisKeys.calcMqDelayedKey(backend.name().toLowerCase(), "");
        if (zsetKey.startsWith(prefix)) {
            return zsetKey.substring(prefix.length());
        }
        return null;
    }

    /**
     * 注册某个 topic 的投递函数
     */
    public void registerDeliverer(String key, String actualTopic,
                                  BiConsumer<Map<String, String>, String> deliverer) {
        delivererRegistry.put(key, (details, _k) -> deliverer.accept(details, actualTopic));
        ensureActiveKey(key);
    }

    /**
     * 投递一条延时消息（Hash + ZSet 全走 Pipeline，一次 IO）
     */
    public void dispatch(String topic, Map<String, String> messageDetails, long delayMillis) {
        String messageId = UUID.randomUUID().toString().replace("-", "");
        String zsetKey = RedisKeys.calcMqDelayedKey(backend.name().toLowerCase(), topic);
        String hashKey = RedisKeys.calcMqDelayedMessageKey(backend.name().toLowerCase(), topic, messageId);
        long expireAt = System.currentTimeMillis() + Math.max(0, delayMillis);

        Map<String, String> detailsCopy = new HashMap<>(messageDetails);
        detailsCopy.put("__message_id__", messageId);
        detailsCopy.put(HEADER_SEND_FAIL_COUNT, "0");

        // Hash 过期时间 = ZSet score + bufferSeconds（永远在 ZSet member 之后才过期）
        long bufferSec = Math.max(properties.getDelay().getTtlBufferSeconds(), 60); // 最小 60s
        Instant hashExpireAt = Instant.ofEpochMilli(expireAt + bufferSec * 1000L);

        // Pipeline: HSETALL + EXPIREAT(对齐 ZSet score + buffer) + ZADD → 1 次 IO
        stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
                ops.opsForHash().putAll(hashKey, detailsCopy);
                ops.expireAt(hashKey, hashExpireAt);
                ops.opsForZSet().add(zsetKey, messageId, expireAt);
                return null;
            }
        });

        delivererRegistry.computeIfAbsent(zsetKey, ignored -> buildAutoDeliverer(topic));
        ensureActiveKey(zsetKey);
        log.debug("延时消息已入队，topic={}, messageId={}, delay={}ms", topic, messageId, delayMillis);
    }

    /**
     * 构造自动 deliverer：到期后把 details 里的 payload + headers + key 用 MqProducerAdapter 投回原 topic。
     * <p>
     * 这样延时消息（sendDelay）和框架重试（RetryEnhancer ZSet）到期后都能正确投递出去。
     */
    private BiConsumer<Map<String, String>, String> buildAutoDeliverer(String topic) {
        return (details, _k) -> {
            MqProducerAdapter adapter = producerAdapterProvider.getIfAvailable();
            if (adapter == null) {
                throw new IllegalStateException("未装配延时消息生产者，topic=" + topic);
            }
            String payload = details.get("payload");
            String messageId = details.getOrDefault("__message_id__", UUID.randomUUID().toString());
            String tag = details.getOrDefault("__tag__", "");
            String key = details.getOrDefault("__key__", "");
            // headers = details - payload - 内部字段（__message_id__ / __tag__ / __key__）
            Map<String, String> headers = extractBusinessHeaders(details);
            YouYuMqMessage.StringPayload reDeliver = new YouYuMqMessage.StringPayload(messageId, topic, headers, payload != null ? payload : "");
            // ⚠️ 直接调 adapter.doSend，不走 YouYuMqTemplate（避免二次包装）
            adapter.doSend(reDeliver, tag.isEmpty() ? null : tag, key.isEmpty() ? null : key);
            log.debug("延时/重试消息已到期投递：topic={}, msgId={}, isRetry={}",
                    topic, messageId, details.getOrDefault(HEADER_IS_RETRY, "false"));
        };
    }

    /**
     * 确保 ZSet key 活跃：内存有就跳过 Redis SET SADD（省一次 IO），没有才持久化
     */
    private void ensureActiveKey(String zsetKey) {
        if (!activeKeys.add(zsetKey)) {
            return;
        }
        stringRedisTemplate.opsForSet().add(activeKeysSetKey, zsetKey);
    }

    // ==================== 轮询调度 ====================

    private void startDispatcher() {
        Runnable loop = () -> {
            while (running.get() && !Thread.currentThread().isInterrupted()) {
                try {
                    boolean anyProcessed = processExpired();
                    if (!anyProcessed) {
                        Thread.sleep(properties.getDelay().getPollTimeoutMs());
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                } catch (Exception e) {
                    metrics.delayedDeliveryFailed("poll");
                    log.error("延时消息调度器异常", e);
                    try {
                        Thread.sleep(properties.getDelay().getPollTimeoutMs());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
            }
            log.info("延时消息调度器已停止");
        };
        dispatcherThread = Thread.ofVirtual().name("mq-delay-dispatcher").start(loop);
    }

    /**
     * Pipeline 批量 ZRANGEBYSCORE（一次 RTT 拿所有 activeKeys 的到期消息）
     */
    @SuppressWarnings("unchecked")
    private boolean processExpired() {
        if (activeKeys.isEmpty()) return false;

        List<String> keys = List.copyOf(activeKeys);
        long now = System.currentTimeMillis();
        int batchSize = properties.getDelay().getBatchSize();

        List<Object> rawResults = stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
                for (String zsetKey : keys) {
                    ops.opsForZSet().rangeByScore(zsetKey, 0, now, 0, batchSize);
                }
                return null;
            }
        });

        boolean anyProcessed = false;
        int i = 0;
        for (String zsetKey : keys) {
            if (i >= rawResults.size()) break;
            Set<String> expired = (Set<String>) rawResults.get(i);
            i++;
            if (expired == null || expired.isEmpty()) continue;

            String topic = parseTopic(zsetKey);
            if (topic == null) continue;
            String lockKey = RedisKeys.calcMqDelayedLockKey(backend.name().toLowerCase(), topic);
            if (!tryLock(lockKey)) continue;

            try {
                processExpiredBatch(zsetKey, expired);
                anyProcessed = true;
            } finally {
                unlock(lockKey);
            }
        }
        return anyProcessed;
    }

    private boolean tryLock(String lockKey) {
        if (distributedLock == null) return true;
        try {
            return distributedLock.tryLock(lockKey, 0, properties.getDelay().getLockTimeoutSeconds());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void unlock(String lockKey) {
        if (distributedLock != null) {
            distributedLock.unlock(lockKey);
        }
    }

    /** 仅删除成功投递的内容。失败时延长内容有效期并推迟下一次投递，避免坏消息阻塞后续批次。 */
    void processExpiredBatch(String zsetKey, Set<String> expired) {
        String topic = parseTopic(zsetKey);
        if (topic == null) return;
        String bk = backend.name().toLowerCase();

        List<String> messageIds = new ArrayList<>(expired);
        List<String> hashKeys = new ArrayList<>(messageIds.size());
        for (String msgId : messageIds) {
            hashKeys.add(RedisKeys.calcMqDelayedMessageKey(bk, topic, msgId));
        }

        // Pipeline 1: 只 HGETALL（不 ZREM，⚠️ 这是关键！等投递成功再删）
        List<Object> results = stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
                for (String hk : hashKeys) {
                    ops.opsForHash().entries(hk);
                }
                return null;
            }
        });

        BiConsumer<Map<String, String>, String> deliverer = delivererRegistry.get(zsetKey);
        Map<String, RetryState> retries = new HashMap<>();
        List<String> toZRem = new ArrayList<>();
        List<String> toDelHash = new ArrayList<>();

        for (int j = 0; j < messageIds.size(); j++) {
            String msgId = messageIds.get(j);
            String hashKey = hashKeys.get(j);
            if (j >= results.size() || !(results.get(j) instanceof Map<?, ?> entries)) {
                metrics.delayedDeliveryFailed("read");
                retries.put(msgId, RetryState.fixed(hashKey, defaultBackoffMs()));
                continue;
            }
            if (entries.isEmpty()) {
                // 多实例可能在加锁前读到同一批 ID。仅实际移除残留索引者记一次失败。
                if (Long.valueOf(1).equals(stringRedisTemplate.opsForZSet().remove(zsetKey, msgId))) {
                    metrics.delayedDeliveryFailed("expired");
                    log.error("延时消息内容已过期，topic={}, messageId={}", topic, msgId);
                }
                continue;
            }
            if (deliverer == null) {
                metrics.delayedDeliveryFailed("no_deliverer");
                log.error("延时消息缺少投递器，保留重试，topic={}, messageId={}", topic, msgId);
                retries.put(msgId, RetryState.fixed(hashKey, defaultBackoffMs()));
                continue;
            }

            // 转 Map<String, String>
            Map<String, String> details = new HashMap<>();
            for (var e : entries.entrySet()) {
                if (e.getKey() instanceof String k && e.getValue() instanceof String v) {
                    details.put(k, v);
                }
            }

            try {
                deliverer.accept(details, topic);
                // 投递成功 → 删 ZSet member + 删 Hash + 清理投递失败快照
                toZRem.add(msgId);
                toDelHash.add(hashKey);
                removeDeliverySnapshot(details, topic);
            } catch (Exception ex) {
                metrics.delayedDeliveryFailed("send");
                log.error("投递到期消息失败，topic={}, messageId={}, 保留等待下次 Poll 重试", topic, msgId, ex);
                retries.put(msgId, handleSendFailure(hashKey, details, topic, ex));
            }
        }

        if (toZRem.isEmpty() && retries.isEmpty()) return;
        long now = System.currentTimeMillis();
        long bufferSec = Math.max(60, properties.getDelay().getTtlBufferSeconds());
        stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
                retries.forEach((id, st) -> {
                    long nextAttempt = now + st.backoffMs();
                    Duration ttl = Duration.ofMillis(st.backoffMs()).plusSeconds(bufferSec);
                    ops.expire(st.hashKey(), ttl);
                    ops.opsForZSet().add(zsetKey, id, nextAttempt);
                    if (st.failCount() != null) {
                        Map<String, String> updates = new HashMap<>();
                        updates.put(HEADER_SEND_FAIL_COUNT, String.valueOf(st.failCount()));
                        if (st.dlqRecordId() != null) {
                            updates.put(HEADER_DLQ_RECORD_ID, st.dlqRecordId());
                        }
                        ops.opsForHash().putAll(st.hashKey(), updates);
                    }
                });
                if (!toZRem.isEmpty()) {
                    ops.opsForZSet().remove(zsetKey, toZRem.toArray());
                }
                if (!toDelHash.isEmpty()) {
                    int batch = 200;
                    for (int from = 0; from < toDelHash.size(); from += batch) {
                        int to = Math.min(from + batch, toDelHash.size());
                        ops.delete(toDelHash.subList(from, to));
                    }
                }
                return null;
            }
        });
    }

    /** 投递失败消息的续期状态。 */
    private record RetryState(String hashKey, long backoffMs, Integer failCount, String dlqRecordId) {
        /** 非投递失败（read / no_deliverer 失败）：固定退避，不计数、不落库 */
        static RetryState fixed(String hashKey, long backoffMs) {
            return new RetryState(hashKey, backoffMs, null, null);
        }
        /** 投递失败：按失败次数指数退避，达到阈值后可能已落快照 */
        static RetryState counted(String hashKey, int failCount, long backoffMs, String dlqRecordId) {
            return new RetryState(hashKey, backoffMs, failCount, dlqRecordId);
        }
    }

    /** 投递失败：累加失败次数、按指数退避，达到阈值后落死信快照（幂等，只落一次）。 */
    private RetryState handleSendFailure(String hashKey, Map<String, String> details, String topic, Exception ex) {
        int failCount = parseFailCount(details.get(HEADER_SEND_FAIL_COUNT)) + 1;
        long backoff = computeDeliveryBackoff(failCount);
        String dlqRecordId = details.get(HEADER_DLQ_RECORD_ID);
        if (dlqRecordId == null || dlqRecordId.isBlank()) {
            int threshold = properties.getDelay().getDeliveryFailThreshold();
            if (threshold > 0 && failCount >= threshold) {
                dlqRecordId = trySaveDeliverySnapshot(details, topic, ex);
            }
        }
        return RetryState.counted(hashKey, failCount, backoff, dlqRecordId);
    }

    /** 落一条投递失败快照；失败只记日志并返回 null（下次失败会再试，不阻断退避重试）。 */
    private String trySaveDeliverySnapshot(Map<String, String> details, String topic, Exception ex) {
        DeadLetterService dlq = deadLetterServiceProvider == null
                ? null : deadLetterServiceProvider.getIfAvailable();
        if (dlq == null) {
            log.warn("未装配死信服务，投递失败消息不落快照，topic={}", topic);
            return null;
        }
        String messageId = details.getOrDefault("__message_id__", "");
        try {
            Long id = dlq.saveDeliveryFailure(
                    messageId,
                    topic,
                    details.get("__tag__"),
                    details.get("__key__"),
                    details.getOrDefault("payload", ""),
                    extractBusinessHeaders(details),
                    ex);
            log.warn("投递失败达到阈值，已落死信快照：id={}, messageId={}, topic={}", id, messageId, topic);
            return id == null ? null : String.valueOf(id);
        } catch (Exception saveEx) {
            log.error("投递失败快照落库失败，topic={}, messageId={}", topic, messageId, saveEx);
            return null;
        }
    }

    /** 投递成功：若之前落过投递失败快照，物理删除。删除失败只记日志（业务侧幂等兜底重复投递）。 */
    private void removeDeliverySnapshot(Map<String, String> details, String topic) {
        String dlqId = details.get(HEADER_DLQ_RECORD_ID);
        if (dlqId == null || dlqId.isBlank()) return;
        if (deadLetterServiceProvider == null) return;
        DeadLetterService dlq = deadLetterServiceProvider.getIfAvailable();
        if (dlq == null) return;
        try {
            dlq.delete(Long.parseLong(dlqId));
            log.info("投递成功，已删除投递失败快照：id={}, topic={}", dlqId, topic);
        } catch (Exception e) {
            log.warn("删除投递失败快照失败：id={}, topic={}", dlqId, topic, e);
        }
    }

    /** 指数退避：delay = min(initial * multiplier^(failCount-1), max) */
    private long computeDeliveryBackoff(int failCount) {
        long initial = Math.max(1, properties.getDelay().getDeliveryRetryInitialMs());
        int multiplier = properties.getDelay().getDeliveryRetryMultiplier();
        long max = properties.getDelay().getDeliveryRetryMaxMs();
        long delay = initial;
        for (int i = 1; i < failCount && delay < max; i++) {
            delay = Math.min(delay * multiplier, max);
        }
        return delay;
    }

    private int parseFailCount(String value) {
        if (value == null || value.isBlank()) return 0;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 从 Hash details 提取业务 headers，剔除框架内部字段（与投递时一致）。 */
    private Map<String, String> extractBusinessHeaders(Map<String, String> details) {
        Map<String, String> headers = new HashMap<>();
        for (Map.Entry<String, String> e : details.entrySet()) {
            String k = e.getKey();
            if (!k.equals("payload") && !k.equals("__message_id__")
                    && !k.equals("__tag__") && !k.equals("__key__")
                    && !k.equals(HEADER_SEND_FAIL_COUNT) && !k.equals(HEADER_DLQ_RECORD_ID)) {
                headers.put(k, e.getValue());
            }
        }
        return headers;
    }

    /** read / no_deliverer 失败时的固定退避（保持历史行为）。 */
    private long defaultBackoffMs() {
        return Math.max(1000L, properties.getDelay().getPollTimeoutMs());
    }

    @Override
    @PreDestroy
    public void destroy() {
        running.set(false);
        if (dispatcherThread != null) {
            dispatcherThread.interrupt();
        }
        // 活跃集合由同一 backend 的实例共享，停机时保留以便恢复。
    }
}
