package com.youyu.order.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.framework.mq.core.SendRequest;
import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.framework.mq.enhancer.dlq.DeadLetterAdminService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * MQ 组件验证 Controller（仅 dev 环境）。
 * <p>
 * 验证链路：发送立即消息 → Consumer 消费；发送延时消息 → ZSet 到期 → 重投 → Consumer 消费
 * 生产环境绝对不会加载（@Profile("dev")）。
 * <p>
 * 类级路径保持单段（原 {@code /test/mq} 两段，与
 * {@code docs/规范/开发规范.md}「接口路径规范」不符）。
 */
@Slf4j
@Tag(name = "MQ 验证（dev）", description = "MQ 组件验证（仅 dev 环境）")
@RestController
@RequestMapping("/mq-test")
@Profile("dev")
@Permission(Permission.STAFF)
public class MqTestController {

    private final YouYuMqTemplate mq;
    private final StringRedisTemplate redis;
    private final DeadLetterAdminService deadLetterAdmin;

    // 和 OrderTimeoutConsumer / SeckillOrderConsumer 监听的 topic/tag 对得上
    private static final String TOPIC_TIMEOUT = "order-timeout-topic";
    private static final String TAG_TIMEOUT = "timeout";
    private static final String TOPIC_SECKILL = "seckill-order-topic";
    private static final String TAG_SECKILL = "create-order";
    // 批量消费测试（BatchTestConsumer）
    private static final String TOPIC_BATCH = "batch-test-topic";
    private static final String TAG_BATCH = "batch";

    public MqTestController(YouYuMqTemplate mq, StringRedisTemplate redis, DeadLetterAdminService deadLetterAdmin) {
        this.mq = mq;
        this.redis = redis;
        this.deadLetterAdmin = deadLetterAdmin;
    }

    /** 发一条立即消息到 order-timeout-topic + timeout tag */
    @Operation(summary = "发一条立即消息到 order-timeout-topic + timeout tag")
    @PostMapping("/immediate")
    public Map<String, Object> sendImmediate(
            @RequestParam(value = "msg", defaultValue = "hello") String msg,
            @RequestParam(value = "key", defaultValue = "") String key) {
        String payload = "{\"test\":\"" + msg + "\",\"ts\":" + System.currentTimeMillis() + "}";
        if (key != null && !key.isEmpty()) {
            mq.sendWithKey(TOPIC_TIMEOUT, TAG_TIMEOUT, key, payload);
        } else {
            mq.send(TOPIC_TIMEOUT, TAG_TIMEOUT, payload);
        }
        log.info("[MQ-TEST] 立即消息已发送：topic={}, tag={}, key={}, payload={}",
                TOPIC_TIMEOUT, TAG_TIMEOUT, key, payload);
        return ok("immediate sent", payload);
    }

    /** 发一条立即消息到 seckill-order-topic + create-order tag */
    @Operation(summary = "发一条立即消息到秒杀 topic")
    @PostMapping("/immediate-seckill")
    public Map<String, Object> sendImmediateSeckill(
            @RequestParam(value = "msg", defaultValue = "seckill-hello") String msg) {
        String payload = "{\"test\":\"" + msg + "\",\"ts\":" + System.currentTimeMillis() + "}";
        mq.send(TOPIC_SECKILL, TAG_SECKILL, payload);
        log.info("[MQ-TEST] 立即消息已发送：topic={}, tag={}, payload={}",
                TOPIC_SECKILL, TAG_SECKILL, payload);
        return ok("immediate seckill sent", payload);
    }

    /** 发 N 条消息到 batch-test-topic，验证批量消费（batchSize=10 整批回调） */
    @Operation(summary = "批量发送消息")
    @PostMapping("/batch")
    public Map<String, Object> sendBatch(
            @RequestParam(value = "count", defaultValue = "15") int count) {
        for (int i = 0; i < count; i++) {
            String payload = "{\"idx\":" + i + ",\"ts\":" + System.currentTimeMillis() + "}";
            mq.send(TOPIC_BATCH, TAG_BATCH, payload);
        }
        log.info("[MQ-TEST] 批量消息已发送：topic={}, tag={}, count={}", TOPIC_BATCH, TAG_BATCH, count);
        return ok("batch sent " + count, "");
    }

    /** 发一条延时消息（默认 10 秒后投递） */
    @Operation(summary = "发送延迟消息")
    @PostMapping("/delay")
    public Map<String, Object> sendDelay(
            @RequestParam(value = "delayMs", defaultValue = "10000") long delayMs,
            @RequestParam(value = "msg", defaultValue = "delay-test") String msg,
            @RequestParam(value = "key", defaultValue = "") String key) {
        String payload = "{\"test\":\"" + msg + "\",\"delayMs\":" + delayMs + ",\"ts\":" + System.currentTimeMillis() + "}";
        SendRequest request = SendRequest.delayed(
                TOPIC_TIMEOUT, TAG_TIMEOUT,
                (key != null && !key.isEmpty()) ? key : null,
                payload, delayMs);
        mq.send(request);
        log.info("[MQ-TEST] 延时消息已发送：topic={}, tag={}, delayMs={}, key={}, payload={}",
                TOPIC_TIMEOUT, TAG_TIMEOUT, delayMs, key, payload);
        return ok("delayed sent, will deliver in " + delayMs + "ms", payload);
    }

    /** 发一条会触发消费失败的立即消息（验证重试→死信链路：重试 2 次后进 yy_mq_dead_letter 表） */
    @Operation(summary = "模拟消费失败（验证重试与补偿）")
    @PostMapping("/fail-consume")
    public Map<String, Object> sendFailConsume(
            @RequestParam(value = "msg", defaultValue = "boom") String msg) {
        // "fail":true 标记 → OrderTimeoutConsumer 检测到后抛异常
        String payload = "{\"test\":\"" + msg + "\",\"fail\":true,\"ts\":" + System.currentTimeMillis() + "}";
        mq.send(TOPIC_TIMEOUT, TAG_TIMEOUT, payload);
        log.info("[MQ-TEST] 失败消息已发送（将触发重试 2 次→死信）：topic={}, tag={}, payload={}",
                TOPIC_TIMEOUT, TAG_TIMEOUT, payload);
        return ok("fail-consume sent, will retry 2 times then enter DLQ", payload);
    }

    /** 查询死信表 yy_mq_dead_letter（验证重试→死信链路是否写入） */
    @Operation(summary = "查询死信")
    @GetMapping("/dead-letter")
    public Map<String, Object> deadLetters() {
        Map<String, Object> r = new HashMap<>();
        r.put("countByStatus", deadLetterAdmin.countByStatus());
        r.put("records", deadLetterAdmin.find(null, null, null, null, 1, 20));
        r.put("ts", System.currentTimeMillis());
        return r;
    }

    /** 看 Redis Stream / ZSet 里当前有啥 */
    @Operation(summary = "查询补偿任务状态")
    @GetMapping("/status")
    public Map<String, Object> status() {
        Map<String, Object> result = new HashMap<>();

        result.put("stream." + TOPIC_TIMEOUT + ".len",
                redis.opsForStream().size("yy:mq:stream:" + TOPIC_TIMEOUT));
        result.put("stream." + TOPIC_SECKILL + ".len",
                redis.opsForStream().size("yy:mq:stream:" + TOPIC_SECKILL));

        String zsetKey = "yy:mq:delayed:redis_stream:" + TOPIC_TIMEOUT;
        Long zcard = redis.opsForZSet().zCard(zsetKey);
        result.put("delay.zcard", zcard);
        if (zcard != null && zcard > 0) {
            Set<ZSetOperations.TypedTuple<String>> top = redis.opsForZSet()
                    .rangeWithScores(zsetKey, 0, Math.min(zcard - 1, 4));
            result.put("delay.top5", top);
        }

        Set<String> activeKeys = redis.opsForSet().members("yy:mq:active_keys:redis_stream");
        result.put("activeKeys", activeKeys);

        return result;
    }

    /** 清空所有 MQ 相关 Redis key（Stream + ZSet + activeKeys Set） */
    @Operation(summary = "重置测试数据")
    @PostMapping("/reset")
    public Map<String, Object> reset() {
        String[] keys = {
                "yy:mq:stream:" + TOPIC_TIMEOUT,
                "yy:mq:stream:" + TOPIC_SECKILL,
                "yy:mq:delayed:redis_stream:" + TOPIC_TIMEOUT,
                "yy:mq:active_keys:redis_stream"
        };
        Map<String, Long> deleted = new HashMap<>();
        for (String k : keys) {
            del(k);
        }
        // 也清 seckill 的 delay zset
        del("yy:mq:delayed:redis_stream:" + TOPIC_SECKILL);

        Map<String, Object> r = new HashMap<>();
        r.put("ok", true);
        r.put("msg", "MQ Redis keys cleared. 现在可以重新发消息测试了");
        r.put("ts", System.currentTimeMillis());
        return r;
    }

    private void del(String key) {
        redis.delete(key);
    }

    private Map<String, Object> ok(String status, String payload) {
        Map<String, Object> r = new HashMap<>();
        r.put("ok", true);
        r.put("status", status);
        r.put("payload", payload);
        r.put("ts", System.currentTimeMillis());
        return r;
    }
}
