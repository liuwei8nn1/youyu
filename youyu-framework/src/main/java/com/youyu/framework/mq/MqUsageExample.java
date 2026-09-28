package com.youyu.framework.mq;

import com.youyu.framework.mq.core.YouYuMqTemplate;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.annotation.MqHandler;
import com.youyu.framework.mq.core.annotation.MqConsumer;
import com.youyu.framework.mq.core.enums.ConsumeFailStrategy;
import com.youyu.framework.mq.core.enums.MessageModel;
import com.youyu.framework.mq.core.MqDelayLevelConverter;
import com.youyu.framework.mq.core.SendRequest;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.List;

/**
 * YouYu MQ 组件使用示例（全注释）
 * <p>
 * 本类纯示例，不会被 Spring 扫描到也不会影响生产。
 * 所有 import 标注用途，所有用法一目了然。
 */
@Slf4j
public class MqUsageExample {

    // ==================== ① 生产者发送 ====================
    // 注入 YouYuMqTemplate，底层自动路由 RocketMQ / Redis Stream / LogOnly

    // @Component
    // public class OrderService {
    //
    //     @Autowired
    //     private YouYuMqTemplate youYuMqTemplate;
    //
    //     // 1. 立即发送（最常用）
    //     public void createOrder(Order order) {
    //         youYuMqTemplate.send("order_create", order);
    //         // ↓ 实际效果：adapter.doSend(topic="order_create", payload=order的JSON)
    //         //   TraceId 自动注入到 headers
    //     }
    //
    //     // 2. 带 KEY 发送（同一 KEY 的消息在 RocketMQ 同 queue，Redis Stream 同一个 Stream key）
    //     public void updateOrder(Order order) {
    //         youYuMqTemplate.sendWithKey("order_update", order.getId(), order);
    //         // ↓ key 用于路由/分区，同一 orderId 的消息有序
    //     }
    //
    //     // 3. 延时发送（底层 ZSet + 虚拟线程轮询）
    //     public void orderTimeout(String orderId) {
    //         youYuMqTemplate.sendDelay("order_timeout", orderId, 30 * 60 * 1000L); // 30 分钟后投递
    //
    //         // 用 RocketMQ 延时等级（18 级）
    //         youYuMqTemplate.sendDelay("order_timeout", orderId,
    //                 MqDelayLevelConverter.toMillis(RocketMqDelayLevel.LEVEL_12)); // 具体看业务 topic 映射
    //     }
    //
    //     // 4. 用 SendRequest 构造更复杂的发送
    //     public void complexSend() {
    //         youYuMqTemplate.send(SendRequest.of("order_create", order)
    //                 .delay(60_000)
    //                 .key("order-" + order.getId())
    //                 .header("custom-k", "custom-v"));
    //     }
    //
    //     // 5. 异步发送（不阻塞当前线程，异常自动打日志）
    //     public void asyncSend() {
    //         youYuMqTemplate.sendAsync(SendRequest.of("xxx", payload));
    //     }
    // }

    // ==================== ② 单条消费（最常用） ====================
    // 类级 @MqConsumer 声明消费组配置，方法级 @MqHandler 声明订阅（topic/tag）
    // Handler 参数写业务类 → 框架自动 JSON 反序列化 → IDE Ctrl+Click 跳发送端

    // @MqConsumer(
    //         group = "youyu_order",              // 消费者组名（框架自动加 application 前缀，类级共享）
    //         failStrategy = ConsumeFailStrategy.RETRY_AND_DLQ,  // 默认策略
    //         maxRetryAttempts = 3,               // 框架重试 3 次（ZSet 指数退避）
    //         retryInitialIntervalMs = 1000,      // 首次 1s
    //         retryMultiplier = 2,                // 每次翻倍（1s → 2s → 4s）
    //         retryMaxIntervalMs = 60_000,        // 封顶 1min
    //         concurrency = 2,                    // 消费线程并发
    //         idempotent = true                   // 默认开启幂等（Redis SETNX 防重）
    // )
    // public class OrderCreateConsumer {
    //
    //     @MqHandler(topic = "order_create")      // ⚠️ 订阅的 topic 放方法上（一个类可写多个 @MqHandler）
    //     public void handle(OrderCreateMessage msg) {
    //         // ✅ Handler 参数写业务类，框架自动反序列化
    //         // ✅ IDE Ctrl+Click msg → 跳 OrderCreateMessage 类 → 直接定位 Producer
    //         // ✅ TraceId 自动注入（MDC 里能看到整条链路）
    //         // ✅ 抛异常自动走 failStrategy 处理（重试/DLQ/Handler）
    //         // ✅ 正常返回 = 自动 ACK
    //
    //         orderService.process(msg);
    //         log.info("订单创建：orderId={}, traceId={}", msg.getOrderId(),
    //                 MDC.get("TraceId"));
    //     }
    // }

    // ==================== ③ 批量消费（batchSize > 0） ====================
    // 适合：积分批量发放、批量刷新本地缓存等场景
    // 语义 = 整批：成功整批 ACK，失败整批交给底层原生重试（RocketMQ 整批 RECONSUME_LATER / Redis Stream 留 Pending）
    // ⚠️ 批量消费不启用框架幂等（idempotent 被忽略）也不启用框架 ZSet 重试/死信，业务 Handler 必须自己幂等

    // @MqConsumer(
    //         group = "youyu_point",
    //         batchSize = 100,                    // ⚠️ 关键：batchSize > 0 触发批量模式
    //         concurrency = 2
    // )
    // public class PointBatchConsumer {
    //
    //     @MqHandler(topic = "point_grant_batch")
    //     public void handle(List<PointMessage> batch) {   // ⚠️ 批量消费 Handler 参数是 List<T>
    //         // ✅ 自动反序列化成 List<PointMessage>
    //         // ✅ 框架不做逐条幂等，业务自行按主键去重保证幂等
    //         // ✅ 成功 = 整批 ACK；失败 = 整批交给底层原生重发
    //
    //         if (batch.isEmpty()) return;
    //         pointService.batchGrant(batch);
    //         log.info("批量发积分：size={}, firstOrderId={}", batch.size(), batch.get(0).getOrderId());
    //     }
    // }

    // ==================== ④ 广播消费（同组多实例都收） ====================
    // 适合：本地缓存刷新（每个节点都要刷新自己的本地缓存）

    // @MqConsumer(
    //         group = "youyu_cache",
    //         model = MessageModel.BROADCASTING,    // ⚠️ 关键：BROADCASTING 模式
    //         // 注意：BROADCASTING 只有 RocketMQ 原生支持；
    //         //      Redis Stream / Kafka 会降级为 CLUSTERING（跨组独立订阅）
    //         failStrategy = ConsumeFailStrategy.RETRY_AND_DLQ,
    //         concurrency = 1
    // )
    // public class LocalCacheRefreshConsumer {
    //
    //     @MqHandler(topic = "local_cache_refresh")
    //     public void handle(CacheRefreshMessage msg) {
    //         // 应用实例 A 收到 → 刷新 A 的本地缓存
    //         // 应用实例 B 收到 → 刷新 B 的本地缓存（同 group 每个实例都收到）
    //         localCache.evict(msg.getKey());
    //     }
    // }

    // ==================== ⑤ 失败处理策略一览 ====================

    // RETRY_AND_DLQ     // 框架重试（ZSet 指数退避）→ 耗尽进 yy_mq_dead_letter 表 → ACK（默认）
    // RETRY_AND_HANDLE  // 框架重试 → 耗尽交给 ConsumeFailHandler Bean（业务可覆盖默认实现）
    // RETRY_AND_REJECT  // 框架重试 → 耗尽抛异常给底层（RocketMQ RECONSUME_LATER / Redis Stream 留 Pending）
    // FAIL_HANDLE       // 不重试 → 直接交给 ConsumeFailHandler

    // 自定义 ConsumeFailHandler（覆盖默认行为，默认只打 WARN + ACK）：
    // @Component
    // public class AlertConsumeFailHandler implements ConsumeFailHandler {
    //     @Override
    //     public void handle(YouYuMqMessage msg, Exception ex, int retryCount, MqMessageContext ctx) {
    //         alertService.sendAlert("MQ消费最终失败", msg.topic(), retryCount, ex);
    //         ctx.writeToDlq(ex);  // 可选写死信表
    //         ctx.ack();           // 最终 ACK（否则消息悬挂）
    //     }
    // }

    // ==================== ⑥ 配置示例 ====================

    // youyu:
    //   mq:
    //     enabled: true
    //     backend: redis_stream       # rocketmq | redis_stream | log_only
    //     delay:
    //       enabled: true
    //       ttl-buffer-seconds: 432000   # 5 天缓冲（Hash TTL = ZSet score + 5 天）
    //       poll-timeout-ms: 300        # ZSet 扫描间隔
    //       batch-size: 500              # 每轮最多取 500 条到期
    //     retry:
    //       enabled: true                # 框架重试总开关（false 则 failStrategy 直接走非重试分支）
    //     dlq:
    //       enabled: true
    //       cleanup-days: 30
    //     idempotent:
    //       enabled: true                # 默认开启，Redis SETNX
    //     properties:
    //       rocketmq:
    //         name-server: ${rocketmq.name-server}
    //       redis-stream:
    //         claim-timeout-ms: 60000    # Pending 认领超时

    // ==================== ⑦ 开发 vs 生产切换 ====================

    // 本地开发（零依赖，只需要 MySQL，默认就是 log_only）：
    //   发消息只打日志，不被消费，无需配置 youyu.mq.backend
    //   需要全链路消费：youyu.mq.backend: redis_stream  # 需要 Redis

    // 测试/生产环境（真实 Broker）：
    //   youyu.mq.backend: rocketmq
    //   rocketmq.name-server: ${NACOS读取}

    // 生产环境：
    //   youyu.mq.backend: rocketmq
    //   其他配置按需调优

    // ==================== ⑧ 生产前 Checklist ====================
    // ✓ 业务 Producer 全迁到 YouYuMqTemplate.send/sendDelay
    // ✓ 业务 Consumer 全迁到 @MqConsumer + @MqHandler
    // ✓ 执行 mq_dead_letter_table.sql（DLQ 表）
    // ✓ 执行 mq_compensation_table.sql（补偿表）
    // ✓ RocketMQ Broker 启动 + Topic 创建（或允许自动创建）
    // ✓ Redis 可用（延时消息 + 幂等 + Pending 认领都依赖它）
    // ✓ 确认 @MqConsumer.retry 开关（生产 true）
    // ✓ 确认 ConsumeFailHandler 默认实现是否需要覆盖
    // ✓ 日志系统里 TraceId 链路打通（发送端 header 注入 → 消费端 MDC 恢复）

    // ==================== ⑨ Kafka 支持（未来扩展） ====================
    // 只需实现 MqProducerAdapter + MqConsumerAdapter 两套接口，
    // 然后自动配置加 @ConditionalOnProperty(name = "youyu.mq.backend", havingValue = "kafka")
    // 业务代码零改动。
}