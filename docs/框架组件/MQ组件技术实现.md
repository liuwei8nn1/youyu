# YouYu MQ 组件 — 技术实现

> **框架维护者入口文档**。业务开发者不需要看这篇，读完 [MQ使用指南.md](./MQ使用指南.md) 够用。
> 本文记录设计决策、数据结构、状态机、装配链路和演进方向，**每次改 MQ 组件必须同步更新**。

---

## 一、架构分层

```
┌─────────────────────────────────────────────────────────────┐
│  业务代码                                                    │
│  YouYuMqTemplate.send(SendRequest)   @MqConsumer + @MqHandler │
└─────────────────────────┬───────────────────────────────────┘
                          │
┌─────────────────────────▼───────────────────────────────────┐
│  ① 核心层（core）                                             │
│  YouYuMqTemplate · SendRequest · YouYuMqMessage              │
│  MqBackend · MqMessageContext · MqTraceSupport                │
│  @MqConsumer · @MqHandler · ConsumeFailStrategy              │
└─────────────────────────┬───────────────────────────────────┘
                          │
┌─────────────────────────▼───────────────────────────────────┐
│  ② 适配器层（adapter）                                        │
│  MqProducerAdapter  ←  RocketMqProducerAdapter               │
│                      ←  RedisStreamProducerAdapter            │
│                      ←  LogOnlyProducerAdapter                │
│  MqConsumerAdapter  ←  RocketMqConsumerAdapter                │
│                      ←  RedisStreamConsumerAdapter            │
│                      ←  LogOnlyConsumerAdapter                │
└─────────────────────────┬───────────────────────────────────┘
                          │
┌─────────────────────────▼───────────────────────────────────┐
│  ③ 增强层（enhancer）                                         │
│  DelayMessageDispatcher（Redis ZSet 延时调度）                  │
│  RetryEnhancer（消费失败指数退避重试）                          │
│  DeadLetterService（死信表写入）                               │
│  IdempotentInterceptor（SETNX 幂等）                            │
│  MessageConverter（JSON 序列化）                               │
└─────────────────────────┬───────────────────────────────────┘
                          │
┌─────────────────────────▼───────────────────────────────────┐
│  ④ 基础设施                                                  │
│  RocketMQ · Redis（Stream/ZSet/Hash/SetNX）· MySQL（补偿表+死信表）│
└─────────────────────────────────────────────────────────────┘
```

分层原则：

1. **业务层只碰 core 层 API**：`YouYuMqTemplate` 和 `@MqConsumer`
2. **core 层不依赖具体实现**：所有底层差异收敛到 Adapter 接口
3. **增强层独立可开关**：每一层都可以关闭（`youyu.mq.*.enabled=false`），不影响其他层

---

## 二、路由三概念分离设计

### 2.1 为什么要独立传递？

传统 RocketMQ 封装常把 topic 和 tag 拼成 `"topic:tag"` 塞进 topic 字段。这么做有三个问题：

1. **语义丢失**：补偿表、死信表、日志里看不出哪个是 topic、哪个是 tag
2. **补偿重发会漏 tag**：重发时要拆字符串、拆错了就发丢
3. **RocketMQ 原生过滤失效**：拼完的 topic 没法在 subscribe(topic, tag) 时单独传 tag

### 2.2 框架的做法

**topic / tag / key / delayMillis 四个概念在 SendRequest 里独立字段**，全程独立传递、独立落库。

```java
public record SendRequest(
        String topic,         // 必填，一级分类
        String tag,           // 可空，二级过滤
        Object payload,
        String key,           // 可空，分区键/业务唯一标识
        long delayMillis,     // 0=无延时
        Map<String, String> headers
) { ... }
```

全链路里没有任何一处 `"topic:tag"` 的字符串拼接：

| 环节 | topic | tag | key |
|------|-------|-----|-----|
| SendRequest 构造 | ✅ 独立 | ✅ 独立 | ✅ 独立 |
| DefaultYouYuMqTemplate.doSend() | `message.topic()` | 第二个参数 | 第三个参数 |
| RocketMqProducerAdapter.setTags() | — | ✅ `message.setTags(tag)` | ✅ `message.setKeys(key)` |
| RedisStreamProducerAdapter.put() | `FIELD_TOPIC` | `FIELD_TAG` | `FIELD_KEY` |
| RocketMqConsumerAdapter.subscribe() | `subscribe(topic, tagExpression)` | ✅ 原生过滤 | — |
| RedisStreamConsumerAdapter 应用层过滤 | 比对 record.topic | 比对 `expectedTag` | — |
| DelayMessageDispatcher.details | `details.put("payload", ...)` | `details.put("__tag__", tag)` | `details.put("__key__", key)` |
| buildAutoDeliverer 到期恢复 | 从 zsetKey 反推 | 从 details.get("__tag__") | 从 details.get("__key__") |
| 补偿表落库 | `topic` 列 | `tag` 列 | `message_key` 列 |
| MessageCompensationService 重发 | `SendRequest.delayed(topic, tag, key, body, delay)` | ✅ | ✅ |

### 2.3 tag 的底层差异

| 底层 | tag 处理方式 | 代码位置 |
|------|-------------|----------|
| **RocketMQ** | `consumer.subscribe(topic, tagExpression)` broker 原生过滤 | RocketMqConsumerAdapter |
| **Redis Stream** | producer 把 tag 写进 record 的 `__tag__` 字段；consumer `processOne()` 里比对 `expectedTag` | RedisStreamProducerAdapter + RedisStreamConsumerAdapter |
| **LogOnly** | 只打日志 | LogOnlyConsumerAdapter |

Redis Stream 没有 broker 端 tag 过滤能力，所以走应用层——**收到一条不属于自己 tag 的消息，直接 XACK 跳过**（不进业务 Handler）。

### 2.4 key 的底层差异

| 底层 | key 作用 | 代码位置 |
|------|----------|----------|
| **RocketMQ** | `message.setKeys(key)` — queue 选择（局部有序）+ Broker 哈希索引（可查询） | RocketMqProducerAdapter |
| **Redis Stream** | key 只作为记录元数据存进 record 的 `__key__` 字段，暂不做 hash 分片（Stream key 始终是 `yy:mq:stream:{topic}`） | RedisStreamProducerAdapter |

---

## 三、Adapter 接口抽象

### 3.1 MqProducerAdapter

```java
public interface MqProducerAdapter {
    void doSend(YouYuMqMessage message, String tag, String key);
    MqBackend backend();
}
```

三个实现：

| 实现 | backend | doSend() 内部做什么 |
|------|---------|---------------------|
| `RocketMqProducerAdapter` | ROCKETMQ | `new Message(topic, body)` → `message.setTags(tag)` → `message.setKeys(key)` → `rocketMQTemplate.asyncSend(dest, msg)` |
| `RedisStreamProducerAdapter` | REDIS_STREAM | `opsForStream().add(yy:mq:stream:{topic}, record)`，record 里 `FIELD_TOPIC` / `FIELD_TAG` / `FIELD_KEY` 独立字段 |
| `LogOnlyProducerAdapter` | LOG_ONLY | 打 INFO 日志，`[MQ-LogOnly] SEND topic={}, tag={}, key={}` |

### 3.2 MqConsumerAdapter

> 消费者注解采用「类级 + 方法级」混合形态：`@MqConsumer`（类级）声明消费组共享配置（group / concurrency / model / 失败重试幂等策略），`@MqHandler`（方法级）声明订阅（topic / tag）。一个 class 可写多个 `@MqHandler` 方法，由 `MqConsumerScanner` 逐个扫描注册。

```java
public interface MqConsumerAdapter {
    void start(String topic, String tag, String group, MqMessageListener listener,
               int concurrency, MessageModel model, int batchSize);
    void stop();
    void ack(String topic, String group, String messageId);
    void nack(String topic, String group, String messageId);
    MqBackend backend();
}
```

三个实现：

| 实现 | start() 内部 | 批量消费（batchSize>0） | listener.onMessage() 异常 |
|------|-------------|------------------------|--------------------------|
| `RocketMqConsumerAdapter` | `subscribe(topic, tagExpression)` + 注册 MessageListenerConcurrently | `setConsumeMessageBatchMaxSize`，一次拉的 msgs 整体回调 `onBatch` | 返回 RECONSUME_LATER 让 RocketMQ 自身重试 |
| `RedisStreamConsumerAdapter` | `XREADGROUP` block + 应用层 tag 比对 | `XREADGROUP COUNT=batchSize` 批量拉取后整体回调 `onBatch` | 不 XACK → 消息留 Pending → Pending 认领会重投 |
| `LogOnlyConsumerAdapter` | 打 INFO 日志 | 忽略 | — |

> 批量消费的重试语义是「整批」：失败整批交给底层原生重试（RocketMQ 整批 RECONSUME_LATER / Redis Stream 整批留 Pending），不走框架 ZSet 重试/死信。详见 [MQ使用指南.md](./MQ使用指南.md) 第 6 节。

### 3.3 Adapter 注册机制

`MqProducerAdapter` 和 `MqConsumerAdapter` 都是 `@ConditionalOnProperty(name = "youyu.mq.backend", havingValue = "...")` 装配的，三个条件互斥，同一时刻只装配一个实现。Auto-configuration 在 `com.youyu.starter.autoconfigure.mq` 包下。

装配顺序：
1. `@ConfigurationProperties(prefix = "youyu.mq")` → `YouYuMqProperties`
2. 根据 `backend` 值装配对应 Adapter
3. 装配 `DefaultYouYuMqTemplate`（持有 `MqProducerAdapter`）
4. 装配 `MqConsumerScanner`（持有 `MqConsumerAdapter`，实现 `SmartInitializingSingleton`，Bean 创建后自动扫 `@MqConsumer`）

> 生产者 / 消费者两侧都通过 `ObjectProvider<MqXxxAdapter>` 取当前 Adapter：取不到时先 `log.error` 打印 `youyu.mq.backend`，再抛 `IllegalStateException`，启动直接失败。
> 典型场景是配了枚举里存在但没有实现的 `kafka`——不再静默跳过消费者，避免「服务正常启动但消息无人消费」。

---

## 四、Redis Stream 数据结构

### 4.1 Producer 端

每个 topic 独立 Stream key：`yy:mq:stream:{topic}`

为什么独立？避免热点 topic 刷屏导致冷门 topic 饥饿。

```
XADD yy:mq:stream:order_create  MAXLEN ~ 100000  *
    __topic__          → "order_create"
    __tag__            → "pay_timeout"
    __key__            → "order-12345"
    __msg_id__         → "a1b2c3d4"
    payload            → "{...订单JSON...}"
    __h__:traceId      → "xxx-xxx-xxx"
    __h__:custom-k     → "custom-v"
```

- `__topic__` / `__tag__` / `__key__` / `__msg_id__`：保留消息自身元数据
- `payload`：业务消息体
- `__h__:` 前缀：框架注入的 headers（TraceId / 自定义 header），consumer 收到后去掉前缀解析

MAXLEN ~ 100000：约 10 万条自动裁剪（用 ~ 近似模式省 CPU）。

### 4.2 Consumer 端

#### Poll 主消费

```java
XREADGROUP GROUP {group} {consumerName}
    COUNT 10 BLOCK 1000 STREAMS yy:mq:stream:{topic} >
```

- 每个 `concurrency` 一个虚拟线程（`Thread.ofVirtual()`）
- 多个 consumer name 共享同一个 consumer group → 自动负载均衡
- block 1s 无消息立即返回

#### Pending 认领

虚拟线程 `PendingScanner` 每 30s 扫所有已注册的 topic+tag+group：

```java
// 1. XPENDING 列出该 group 全部未 ACK 的消息（带 idle 时间）
XPENDING yy:mq:stream:{topic} {group} - + 1000

// 2. 应用层过滤出 idle 超过 60s 的消息
//    ⚠️ 若一条都没有，直接跳过 —— 绝不能把空 ids 传给 XCLAIM，
//      否则 Redisson 的 xClaim 会 Assert.notEmpty 抛
//      "Ids collection must not be empty!"（曾每 30s 刷一次 WARN 的根因）

// 3. 拿到非空 ids 才认领
XCLAIM yy:mq:stream:{topic} {group} "pending-scanner" 60000 <id1> <id2> ...

// 4. 认领到的 record → processOne() 再次交给业务 Handler
//    不吞异常：Handler 再抛 → 再挂 Pending → 下一轮认领
```

### 4.3 Consumer Group 创建

第一次 start() 时 `XGROUP CREATE`，如果组已存在会抛 `BUSYGROUP`，框架 catch 住忽略。

---

## 五、延时消息（Redis ZSet）

### 5.1 设计决策

**为什么不用 RocketMQ 原生延时？** RocketMQ 社区版只支持 18 级固定延时（10s → 2h），业务没法用精确毫秒数。**绕开**：生产用 RocketMQ 做立即消息，延时统一用 Redis ZSet 做毫秒级。

### 5.2 数据结构

```
ZADD yy:mq:delayed:{backend}:{topic}  {score=now + delayMillis}  {member=messageId}
HSETALL yy:mq:delayed_message:{backend}:{messageId}
    payload           → "{...}"
    __message_id__    → "uuid"
    __tag__           → "cancel"
    __key__           → "order-123"
    __h__:traceId     → "xxx"
    ...其他 headers

// Hash 过期时间 = score + 5 天缓冲
EXPIREAT yy:mq:delayed_message:{...}  {score + 5天}

// 活跃 topic 集合（服务重启恢复用）
SADD yy:mq:active_keys:{backend}  yy:mq:delayed:{backend}:{topic}
```

### 5.3 过期 Hash 的兜底

Hash 过期时间 = ZSet score + `ttlBufferSeconds`（默认 5 天）。

**为什么要加缓冲？** 保证 Hash 永远在 ZSet member 之后才过期：

- ZSet member 过期 → ZSETBYSCORE 不会再扫到 → buildAutoDeliverer 不会调
- Hash 过期 → 消息体没了，但 ZSet 也不扫这个 messageId，**不会导致空指针**

所以就算业务服务挂了 5 天才起来，ZSet member 也早就过期了、Hash 也过期了、两条链同时清理——**不会产生无效投递**。

### 5.4 到期轮询

```java
// 虚拟线程 DelayDispatcher，每 pollTimeoutMs（默认 300ms）跑一次
ZRANGEBYSCORE yy:mq:delayed:{backend}:{topic} 0  {now}  WITHSCORES  LIMIT 0 500

// 到期消息取出后
HGETALL yy:mq:delayed_message:{backend}:{messageId}  // 取 details
// 调 buildAutoDeliverer(details, topic)
// 内部读 __tag__ / __key__ → adapter.doSend(message, tag, key) 重新投原 topic
// ZREM + DEL（Pipeline）
```

### 5.5 重启恢复

应用启动时 `DelayMessageDispatcher.start()`：

```
1. SMEMBERS yy:mq:active_keys:{backend}        // 拿所有有延时消息的 topic ZSet key
2. 遍历每个 ZSet key：
   a. ZCARD 检查是否还有 member
   b. 有 → 自动 buildAutoDeliverer(topic) 注册到 delivererRegistry
3. delivererRegistry.putIfAbsent 保证幂等（同一个 zsetKey 不会注册两次）
```

**为什么 ZSet member 扫不完？** ZSet 的 member 是 **带 score 的**，score 是到期时间戳。Redis ZSet 自带过期语义，member 到点后要么被我们的 Poll 取走、要么等 TTL（ZSet 本身没有 per-member TTL，但 ZSet 整体不会自动删 member）。

⚠️ **重要**：如果服务挂了 N 天（N > ttlBufferSeconds）才起来，Hash 过期了 → ZSet member 还在但投不出去 → `ZRANGEBYSCORE` 取到 → `HGETALL` 空 → buildAutoDeliverer 里 payload=null → adapter.doSend 时 payload 是空串。**这是极端降级路径**，日志会 WARN 但不会 crash。

### 5.6 buildAutoDeliverer 的 tag/key 恢复

之前有个 Bug（在这次修复里）：buildAutoDeliverer 只恢复了 key，没恢复 tag，`doSend` 只传了 2 参数。修复后读 `details.getOrDefault("__tag__", "")`，`doSend(msg, tag, key)` 3 参数齐全。

DelayMessageDispatcher.dispatch() 写入的 details Map 里已经包含了 `enrichedHeaders`（来自 DefaultYouYuMqTemplate.send()），其中有 `__tag__` 和 `__key__`，所以链路闭环。

---

## 六、消费重试（RetryEnhancer）

### 6.1 流程

```
业务 Handler 抛 Exception
    ↓
RetryEnhancer.handleConsumeFailure(message, ex, ctx, failStrategy, policy, adapter)
    ↓
@MqConsumer.retry == false ?  ──yes──▶ 直接走 failStrategy 非重试分支
    ↓ no
    ↓
retryCount >= maxRetryAttempts ?  ──yes──▶ 走 failStrategy 非重试分支（DLQ/HANDLE/REJECT）
    ↓ no
    ↓
计算退避延时（指数公式）→ RetryPolicy.computeDelayMs(retryCount)
    ↓
投递 ZSet 延时队列（DelayMessageDispatcher.dispatch()）
    details.put("payload", extractPayload(message))
    details.putAll(headers)      // headers 里有 __tag__ + __key__ + TraceId
    details.put("__is_retry__", "true")
    ↓
ackSourceMessage(adapter, message)    // ⚠️ 先 dispatch 再 ACK（关键顺序）
    ↓
buildAutoDeliverer 到期后重新投原 topic
    ↓
再次 MqConsumerScanner → 再次 Handler（headers 里 RetryCount+1）
```

### 6.2 关键顺序：先 dispatch 再 ACK

```java
dispatcher.dispatch(backend, message.topic(), details, delayMs);  // ZSet 入队成功
ackSourceMessage(adapter, message);                                // 原消息 ACK
```

为什么这个顺序？如果 ZSet 入队失败（Redis 挂了），消息还留在底层队列里——下次 Poll 会重新消费，不会丢。如果 ZSet 入队成功但 ACK 失败，**最坏情况是同一条消息会被消费两次**（重试路径 + 底层自身重试路径）——消费端幂等兜底。

### 6.3 和底层重试的解耦

框架重试走 Redis ZSet，和 RocketMQ 原生重试、Redis Stream 自身重试 **解耦**。

| failStrategy | 框架重试耗尽后 | 底层行为 |
|-------------|---------------|---------|
| RETRY_AND_DLQ | 写死信表 + ACK | RocketMQ：不再重试；Redis Stream：不再重试 |
| RETRY_AND_HANDLE | 交给 ConsumeFailHandler + ACK | 同上 |
| RETRY_AND_REJECT | 抛异常 | RocketMQ：RECONSUME_LATER 走自己的重试（最多 16 次）；Redis Stream：留 Pending 等认领 |
| FAIL_HANDLE | 不重试，直接 ConsumeFailHandler | 同上 |

### 6.4 RetryEnhancer 在 ZSet 里存的 details

RetryEnhancer.dispatchRetry() 里的 details Map：

```java
details.put("payload", extractPayload(message));
details.putAll(headers);   // headers 包含 __tag__ + __key__ + TraceId + RetryCount + IsRetry
```

headers 从 `message.headers()` 复制过来——**Producer 写入时已经包含了 `__tag__` / `__key__`**，所以重试路径里 tag/key 自然跟着走，不需要额外 put。

---

## 七、死信表（DeadLetterService）

### 7.1 谁写

框架 RetryEnhancer 在 failStrategy 进入 DLQ 分支时写；或者 ConsumeFailHandler 里手动 `ctx.writeToDlq(ex)` 写。

### 7.2 表结构

`youyu-framework/sql/mq-dead-letter-table.sql`，字段：`message_id` / `service_name` / `topic` / `tag` / `message_key` / `consumer_group` / `payload` / `headers_json` / `final_retry_count` / `last_error_message` / `error_stack_trace` / `mq_backend` / `dead_at` / `status`（0=待处理 1=重放成功 2=重放失败 3=已忽略）/ `replayed_at` / `replay_by` / `create_time` / `update_time`。

`service_name` 取消费者服务的 `spring.application.name`，多服务共用一张表时用于隔离；
`tag` / `message_key` 显式落列（`headers_json` 里也有副本），因为重放必须原样带回去。

### 7.3 重放

`DeadLetterReplayService.replayById()` 通过 `sendWithoutCompensation` 重投原 topic，并原样带上 `topic / tag / key`——
RocketMQ 消费端是 `subscribe(topic, tagExpression)`，只传 topic + payload 会让消息投出去也没人消费；
用普通 `send` 还会在失败时再写一条补偿记录，因此必须走 `sendWithoutCompensation`。

运维入口：框架提供 `AbstractDeadLetterController` 基类（`/mq-dead-letter`，平台员工校验），
各服务只写薄 Controller；管理端页面为 `系统管理 > MQ 死信`，可按服务下拉查询 / 重放 / 忽略 / 删除。
死信没有自动重放任务。


---

## 八、补偿表（MessageCompensation）

### 8.1 谁写

`DefaultYouYuMqTemplate.handleSendFailure()` 发送失败兜底——**只在 adapter.doSend() 抛异常时写**，不是发送前写。

这是"发送失败才落库"的兜底补偿（普通 send 路径），能救"MQ 不可用"，但不救"提交后、发送前崩溃"的丢失窗口。
事务级可靠由严格模式 `sendStrict` 提供（见 MQ消息补偿.md「三.4 严格模式」）：事务内预写 `record_type=1`，
提交后自动发送，成功即删。

### 8.2 字段

`youyu-framework/sql/mq-compensation-table.sql`：

| 列 | 类型 | 说明 |
|----|------|------|
| `topic` | VARCHAR(100) | 纯 topic |
| `tag` | VARCHAR(50) | 独立 |
| `message_key` | VARCHAR(100) | 独立 |
| `delay_millis` | BIGINT | 原始延时毫秒数 |
| `message_body` | TEXT | payload JSON |

**没有拼接**。topic / tag / message_key / delay_millis 四列分别存。

### 8.3 重发

`MessageCompensationService.execute()` 状态机：

```
status=0（待处理，next_retry_time 到点）
status=1（处理中，CAS 抢占 markAsProcessing）
status=2（成功终态）
status=0（失败未达上限，退避后回到待处理）
status=3（失败终态，需人工介入）
```

重发调用：

```java
SendRequest request = SendRequest.delayed(
    record.getTopic(),
    record.getTag(),          // ✅ 独立
    record.getMessageKey(),    // ✅ 独立（之前的 Bug 漏传了）
    record.getMessageBody(),
    record.getDelayMillis()   // ✅ 独立
);
youYuMqTemplate.send(request);
```

之前的 Bug 是 `destination = topic + ":" + tag; send(destination, body)`——完全没传 key，topic/tag 拼了违反三概念分离。已修复。

详见 [MQ消息补偿.md](./MQ消息补偿.md)。

---

## 九、幂等检查（IdempotentInterceptor）

消费端默认开启。Redis SETNX + TTL：

```java
String key = "yy:mq:idempotent:{backend}:{messageId}";
Boolean first = stringRedisTemplate.opsForValue()
    .setIfAbsent(key, "1", Duration.ofSeconds(ttlSeconds));
if (Boolean.TRUE.equals(first)) {
    // 首次消费 → 进业务 Handler
} else {
    // 命中幂等 → 直接 ACK 跳过
}
```

### 9.1 谁保证幂等？

**两级**：

1. **框架层**：IdempotentInterceptor 按 messageId 防重复（覆盖"补偿重发"、"RetryEnhancer 到期投递"、"Pending 认领"这些路径）
2. **业务层**：Handler 内部自己的幂等（比如按订单号唯一约束、状态机判断）

框架层幂等解决了"同一条消息被框架重复投递"的问题；业务层幂等解决了"不同消息业务上撞"的问题。

### 9.2 幂等失败（Redis 不可用）

`IdempotentInterceptor` 里 catch Exception → **降级放行**（进业务 Handler）+ 打 WARN。不让 Redis 挂了阻塞消费。

---

## 十、TraceId 链路

### 10.1 发送端

`DefaultYouYuMqTemplate.send()` 里：

```java
String traceId = MqTraceSupport.generateOrGet();  // 有就取当前的，没有就生成
enrichedHeaders.put(MqTraceSupport.HEADER_TRACE_ID, traceId);
```

### 10.2 消费端

`MqConsumerScanner` 里：

```java
MqTraceSupport.restoreFrom(message);  // 从 headers 取 TraceId → MDC.put("TraceId", ...)
try {
    // 业务 Handler
} finally {
    MqTraceSupport.clearTraceId();  // ThreadLocal 清理
}
```

---

## 十一、Bean 装配链路

```
Spring Boot 启动
    ↓
Auto-Configuration（com.youyu.starter.autoconfigure.mq）
    ↓
@ConfigurationProperties("youyu.mq") → YouYuMqProperties
    ↓
┌─ RocketMqProducerAdapter    @ConditionalOnProperty(havingValue="rocketmq")
├─ RocketMqConsumerAdapter    同上
├─ RedisStreamProducerAdapter @ConditionalOnProperty(havingValue="redis_stream")
├─ RedisStreamConsumerAdapter 同上
└─ LogOnlyProducerAdapter     @ConditionalOnProperty(havingValue="log_only", matchIfMissing=true)
└─ LogOnlyConsumerAdapter     同上
    ↓
DefaultYouYuMqTemplate（持有 MqProducerAdapter）
    ↓
MqConsumerScanner              持有 MqConsumerAdapter + RetryEnhancer + IdempotentInterceptor
                                实现 SmartInitializingSingleton → 启动后自动扫 @MqConsumer
    ↓
DelayMessageDispatcher（Redis ZSet 虚拟线程轮询）
RetryEnhancer + RetryPolicy
DeadLetterService + DeadLetterRepository（MyBatis-Plus）
IdempotentInterceptor
MessageConverter（Jackson）
MessageCompensationService（MybatisMessageCompensationRepository + MessageCompensationTask）
    ↓
业务 Bean 注入 YouYuMqTemplate / 标注 @MqConsumer
```

条件装配约束：

1. `youyu.mq.backend` 决定 Adapter，Adapter 决定 DefaultYouYuMqTemplate 构造器
2. 补偿表（`mq.message_compensation.enabled`）和死信表（`youyu.mq.dlq.enabled`）独立，互不依赖
3. `MqProducerAdapter` / `MqConsumerAdapter` 按 backend 互斥装配；缺失时启动失败（明确报错），不会静默跳过消费者

---

## 十二、可配置项全表

| 配置 | 默认 | 说明 |
|------|------|------|
| `youyu.mq.enabled` | `true` | MQ 组件总开关 |
| `youyu.mq.backend` | `log_only` | `rocketmq` / `redis_stream` / `log_only`；其他值（含枚举中未实现的 `kafka`）启动失败 |
| `youyu.mq.delay.enabled` | `true` | 延时消息总开关 |
| `youyu.mq.delay.ttl-buffer-seconds` | `432000` | Hash TTL = ZSet score + 缓冲秒数（最小 60） |
| `youyu.mq.delay.poll-timeout-ms` | `300` | ZSet 轮询间隔 |
| `youyu.mq.delay.batch-size` | `500` | 每轮取多少到期消息 |
| `youyu.mq.retry.enabled` | `true` | 框架重试总开关 |
| `youyu.mq.dlq.enabled` | `true` | 死信表写入开关 |
| `youyu.mq.dlq.table-name` | `yy_mq_dead_letter` | |
| `youyu.mq.dlq.max-stack-trace-length` | `4096` | 死信堆栈截断长度（字符数） |
| `youyu.mq.idempotent.enabled` | `true` | 幂等检查开关 |
| `youyu.mq.idempotent.ttl-seconds` | `3600` | 幂等 key 过期时间 |
| `youyu.mq.compensation.enabled` | `true` | 补偿总开关 |
| `youyu.mq.compensation.strict-grace-seconds` | `5` | 严格模式预写记录宽限期（宽限期内补偿扫描器不接管，见 MQ消息补偿.md「三.4」） |
| `youyu.mq.compensation.schedule.enabled` | **`false`** | **补偿定时任务开关，默认不装配** |

---

## 十三、Metrics 埋点（Micrometer）

框架层埋一次，所有接入 MQ 的服务自动带上指标（未装配 Actuator 时静默降级为不采集）。
指标统一打 `application` 标签（starter 的 `ManagementDefaultsEnvironmentPostProcessor` 注入）。

| 指标（Prometheus 名） | 类型 | 标签 | 埋点位置 |
|------|------|------|------|
| `mq_send_duration_seconds_*` | Timer | `topic` `result=ok/fail` | `DefaultYouYuMqTemplate.timedSend`（底层发送 + 延时分发） |
| `mq_send_fail_total` | Counter | `topic` | 发送失败时（含落补偿表的消息） |
| `mq_consume_duration_seconds_*` | Timer/直方图 | `topic` `group` | `MqConsumerScanner`（每个订阅注册一次，单条/整批都计时；带 `_bucket`） |
| `mq_consume_fail_total` | Counter | `topic` `group` | 消费异常交给重试/死信链路前 |
| `yy_mq_compensation_pending` | Gauge | `application` | `MqBacklogMetrics`（15s 刷补偿表 status=0 行数） |
| `yy_mq_dead_letter` | Gauge | `application` | `MqBacklogMetrics`（15s 刷死信表行数合计） |

设计约束：

1. **Gauge 只读内存**：`MqBacklogMetrics` 由内部守护线程定时查库写 `AtomicLong`，
   scrape 线程零 IO；两个 Gauge 始终注册（仓储未装配或表未建时为 0）。
2. **Timer 按订阅预注册**：消费侧 topic/group 固定，`registerConsumer` 时注册一次，
   消息处理零查找开销。
3. **消费耗时用固定 SLO 桶求 P95**：注册时只声明 `serviceLevelObjectives`
   （10/25/50/100/200/500ms/1s），Prometheus 暴露 8 个 `le`（7 个边界 + `+Inf`）。
   不要叠加 `publishPercentileHistogram()`——实测会额外导出 Micrometer 默认的约 68 个指数桶（共 76 个 `le`），
   与「固定少量桶」的初衷不符。客户端分位（`publishPercentiles`）产生的 `{quantile}` 无法跨实例合并，
   只能用桶做 `histogram_quantile(0.95, sum by (le) (rate(..._bucket[5m])))`；桶边界固定在同一处代码，
   保证各服务/实例一致。注意最高的有限桶是 1s，真实 P95 超过 1s 时图会贴在 1000ms，
   若消费耗时可能超过 1s，需要在 SLO 里补 2s/5s。
4. Bean 由 starter `YouYuMqAutoConfiguration` 装配（`MqBacklogMetrics` 实现 `MeterBinder`，
   Micrometer 自动绑定）。

---

## 十四、演进路线

| 待办 | 说明 | 优先级 |
|------|------|--------|
| **Kafka 适配器** | 实现 `MqProducerAdapter` + `MqConsumerAdapter`，业务代码零改动 | 中 |
| **消费延迟指标** | 消息产生 → 消费完成的端到端延迟（需要消息带时间戳） | 低 |
| **批量消费单条精细重试** | 目前重试粒度是整批，批量里哪条失败了整批重来 | 低 |

> Transactional Outbox 已通过严格模式 `sendStrict` 落地（复用补偿表：事务内预写 `record_type=1`、
> 提交后发送、成功即删），用法见 MQ消息补偿.md「三.4 严格模式」。
> 运维 HTTP 接口（补偿 + 死信的统计 / 分页 / 重放）已内置抽象基类
> `AbstractMqCompensationController` / `AbstractDeadLetterController`，
> 业务接入只需一个 `@RestController` 空子类，不需要 starter 统一注册。