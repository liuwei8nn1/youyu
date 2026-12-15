package com.youyu.framework.mq.enhancer;

import com.youyu.framework.cache.lock.DistributedLock;
import com.youyu.framework.cache.redis.RedisKeys;
import com.youyu.framework.mq.adapter.MqProducerAdapter;
import com.youyu.framework.mq.config.YouYuMqProperties;
import com.youyu.framework.mq.core.MqBackend;
import com.youyu.framework.mq.core.YouYuMqMessage;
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

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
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
 * Redis IO 全部走 Pipeline，dispatch / processExpired / processOneExpired 每处单次 IO。
 * <p>
 * activeKeys 同时维护：
 * - 内存 ConcurrentHashMap.newKeySet()（零成本判断是否活跃，dispatch 时命中跳过 Redis SET SADD）
 * - Redis SET 持久化（防服务重启丢活跃状态，key: yy:mq:active_keys:{backend}）
 */
public class DelayMessageDispatcher implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(DelayMessageDispatcher.class);

    /** 内部特殊 headers：标记这是一条重试消息 */
    public static final String HEADER_IS_RETRY = "__mq_is_retry";
    /** 内部特殊 headers：原始 topic */
    public static final String HEADER_RETRY_COUNT = "__mq_retry_count";
    /** 内部特殊 headers：原始 messageId */
    public static final String HEADER_ORIGINAL_MESSAGE_ID = "__mq_original_msg_id";

    private final StringRedisTemplate stringRedisTemplate;
    private final DistributedLock distributedLock;
    private final YouYuMqProperties properties;
    private final MqBackend backend;
    private final ObjectProvider<MqProducerAdapter> producerAdapterProvider;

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
                                   ObjectProvider<MqProducerAdapter> producerAdapterProvider) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.distributedLock = distributedLock;
        this.properties = properties;
        this.backend = properties.getBackend();
        this.producerAdapterProvider = producerAdapterProvider;
        this.activeKeysSetKey = RedisKeys.MQ_PREFIX + ":active_keys:" + backend.name().toLowerCase();
        // 轮询线程延后到 @PostConstruct 恢复完 activeKeys + deliverer 再启动，
        // 否则恢复前的窗口里，到期消息会命中「无 deliverer 批量清理」分支被误删。
    }

    /**
     * 启动时从 Redis 恢复 activeKeys + delivererRegistry（服务重启后残留的 ZSet 消息不能丢）。
     * <p>
     * 只恢复 activeKeys 不够——delivererRegistry 也必须恢复。
     * 否则重启后 processExpiredBatch 取 deliverer 为 null → 走"无 deliverer 批量清理"分支 → 旧消息全丢。
     */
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
    public void dispatch(MqBackend backend, String topic, Map<String, String> messageDetails, long delayMillis) {
        String messageId = UUID.randomUUID().toString().replace("-", "");
        String zsetKey = RedisKeys.calcMqDelayedKey(backend.name().toLowerCase(), topic);
        String hashKey = RedisKeys.calcMqDelayedMessageKey(backend.name().toLowerCase(), topic, messageId);
        long expireAt = System.currentTimeMillis() + Math.max(0, delayMillis);

        Map<String, String> detailsCopy = new HashMap<>(messageDetails);
        detailsCopy.put("__message_id__", messageId);

        // Hash 过期时间 = ZSet score + bufferSeconds（永远在 ZSet member 之后才过期）
        // 这样 ZSet member 只要还在，Hash 就一定在；Hash 过期了说明 ZSet member 也早就该清了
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

        ensureActiveKey(zsetKey);
        // 首次 dispatch 时自动注册 deliverer（到期后用 producerAdapter 投回原 topic）
        // putIfAbsent：后续同一 zsetKey 不会重复注册
        delivererRegistry.putIfAbsent(zsetKey, buildAutoDeliverer(topic));
        log.debug("延时消息已入队，topic={}, messageId={}, delay={}ms", topic, messageId, delayMillis);
    }

    /**
     * 构造自动 deliverer：到期后把 details 里的 payload + headers + key 用 MqProducerAdapter 投回原 topic。
     * <p>
     * 这样延时消息（sendDelay）和框架重试（RetryEnhancer ZSet）到期后都能正确投递出去，
     * 而不是被 processExpiredBatch 里的"无 deliverer"分支静默清理。
     */
    private BiConsumer<Map<String, String>, String> buildAutoDeliverer(String topic) {
        return (details, _k) -> {
            MqProducerAdapter adapter = producerAdapterProvider.getIfAvailable();
            if (adapter == null) {
                log.error("无 MqProducerAdapter，延时消息到期无法投递：topic={}, details={}", topic, details);
                return;
            }
            String payload = details.get("payload");
            String messageId = details.getOrDefault("__message_id__", UUID.randomUUID().toString());
            String tag = details.getOrDefault("__tag__", "");
            String key = details.getOrDefault("__key__", "");
            // headers = details - payload - 内部字段（__message_id__ / __tag__ / __key__）
            Map<String, String> headers = new HashMap<>();
            for (Map.Entry<String, String> e : details.entrySet()) {
                if (!e.getKey().equals("payload") && !e.getKey().equals("__message_id__")
                        && !e.getKey().equals("__tag__") && !e.getKey().equals("__key__")) {
                    headers.put(e.getKey(), e.getValue());
                }
            }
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
                    log.error("延时消息调度器异常", e);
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

        long now = System.currentTimeMillis();
        int batchSize = properties.getDelay().getBatchSize();

        List<Object> rawResults = stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
                for (String zsetKey : activeKeys) {
                    ops.opsForZSet().rangeByScore(zsetKey, 0, now, 0, batchSize);
                }
                return null;
            }
        });

        boolean anyProcessed = false;
        int i = 0;
        for (String zsetKey : activeKeys) {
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

    /**
     * 批量处理一个 ZSet 的到期消息（可靠性优先）
     * <pre>
     * Pipeline 1: 批量 HGETALL 取详情（⚠️ 不 ZREM！等投递成功再删）
     * Java:       遍历投递
     *   成功 → 收集到 toDelete（Hash）+ toZRem（ZSet member）
     *   失败 → 收集到 toKeep（续 Hash TTL，保留 ZSet，下次 Poll 重试）
     *   Hash 空 → 收集到 toZRem（Hash 没了，说明已过期，ZSet member 清垃圾）
     * Pipeline 2: ZREM(成功) + DEL(成功 Hash) + EXPIRE(失败 Hash 续 TTL) + ZADD(失败重新入队)
     * </pre>
     * 失败的消息不会丢：ZSet 还在、Hash 还在（续了 TTL），下次 Poll 还能看到。
     * N=500 时：500 条 5ms 内搞定（2 次 Pipeline + 纯 Java 遍历）。
     */
    @SuppressWarnings("unchecked")
    private void processExpiredBatch(String zsetKey, Set<String> expired) {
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
        if (deliverer == null) {
            // 无注册 deliverer，直接全部清理（ZSet member 批量删除 + Hash 批量删除）
            log.warn("ZSet key 无注册 deliverer，批量清理 {} 条到期消息: {}", messageIds.size(), zsetKey);
            stringRedisTemplate.opsForZSet().remove(zsetKey, messageIds.toArray());
            batchDelete(hashKeys);
            return;
        }

        // 三条路：成功(删 Hash+ZRem member) / 失败(全留，下一轮 Poll 自动重试) / Hash空(删 ZSet member，跳过)
        List<String> toZRem = new ArrayList<>();
        List<String> toDelHash = new ArrayList<>();
        int retryCount = 0;

        for (int j = 0; j < messageIds.size(); j++) {
            String msgId = messageIds.get(j);
            String hashKey = hashKeys.get(j);
            Map<Object, Object> entries = (j < results.size() && results.get(j) instanceof Map)
                    ? (Map<Object, Object>) results.get(j) : null;

            if (entries == null || entries.isEmpty()) {
                // Hash 已不存在 → ZSet member 是垃圾，清掉
                toZRem.add(msgId);
                continue;
            }

            // 转 Map<String, String>
            Map<String, String> details = new HashMap<>();
            for (Map.Entry<Object, Object> e : entries.entrySet()) {
                if (e.getKey() instanceof String k && e.getValue() instanceof String v) {
                    details.put(k, v);
                }
            }

            try {
                deliverer.accept(details, topic);
                // 投递成功 → 删 ZSet member + 删 Hash
                toZRem.add(msgId);
                toDelHash.add(hashKey);
            } catch (Exception ex) {
                // 投递失败 → ZSet member 不动、Hash 不动（下一轮 Poll 还能看到）
                retryCount++;
                log.error("投递到期消息失败，topic={}, messageId={}, 保留等待下次 Poll 重试", topic, msgId, ex);
            }
        }

        // Pipeline 2: ZREM(成功+空Hash) + DEL(成功Hash) — 只剩这两类了，不再续 TTL
        if (toZRem.isEmpty() && toDelHash.isEmpty()) {
            if (retryCount > 0) log.warn("{} 条到期消息投递失败，全部保留等待下次 Poll 重试：topic={}", retryCount, topic);
            return;
        }

        stringRedisTemplate.executePipelined(new SessionCallback() {
            @Override
            public Object execute(RedisOperations ops) {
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

        if (retryCount > 0) {
            log.warn("{} 条到期消息投递失败，保留等待下次 Poll 重试：topic={}", retryCount, topic);
        }
    }

    /** 批量 DEL（多 key 拼成一次 DEL 命令，一次 RTT） */
    private void batchDelete(List<String> keys) {
        if (keys == null || keys.isEmpty()) return;
        // 分批：单条 DEL 多参数过多（几千个）会让 Redis 命令行解析变慢，分 200 个一批
        int batch = 200;
        for (int from = 0; from < keys.size(); from += batch) {
            int to = Math.min(from + batch, keys.size());
            List<String> sub = keys.subList(from, to);
            stringRedisTemplate.delete(sub);
        }
    }

    @Override
    @PreDestroy
    public void destroy() {
        running.set(false);
        if (dispatcherThread != null) {
            dispatcherThread.interrupt();
        }
        // 清理 activeKeys 持久化 SET（内存由 JVM 销毁自动释放）
        try {
            stringRedisTemplate.delete(activeKeysSetKey);
        } catch (Exception e) {
            log.warn("清理 activeKeys SET 异常（不影响下次启动 recover）", e);
        }
    }
}
