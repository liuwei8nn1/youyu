# YouYu MQ 组件 — 使用指南

> **业务开发者入口文档**。读完这一篇就能写生产者和消费者、配延时、开重试、用补偿。
> 底层设计见 [MQ组件技术实现.md](./MQ组件技术实现.md)。

---

## 一、核心概念

| 概念 | 说明 | 是否独立传递 |
|------|------|--------------|
| **topic** | 一级分类（必填）。一个 topic 管一类消息，比如 `order_create`、`order_timeout` | ✅ 独立 |
| **tag** | 二级分类 / 消费端过滤（可选）。同一个 topic 下细分，比如 `order_timeout` topic 下有 `cancel`、`pay_timeout` 两个 tag | ✅ 独立 |
| **key** | 业务唯一标识 / 分区键（可选）。RocketMQ 下同一 key 进同一 queue 保持局部有序；Redis Stream 下 key 仅作为记录元数据 `__key__` 字段存下，暂不做 hash 分片 | ✅ 独立 |

**不要把 topic 和 tag 拼成 `"topic:tag"`**。tag 有独立语义，补偿表和死信表也分别落库。三个概念必须分开传。

### 底层差异

| 能力 | RocketMQ | Redis Stream | LogOnly |
|------|----------|--------------|---------|
| tag 过滤 | ✅ broker 原生过滤 | ⚠️ 应用层过滤（收到后比对） | — |
| key 分区/有序 | ✅ 原生 queue 选择 | ❌ 暂不做 hash 分片（key 仅存为 `__key__` 字段） | — |
| 延时消息 | ❌ 18 级固定（**框架不直接用**） | ✅ Redis ZSet 毫秒级（框架统一实现） | — |
| 广播消费 | ✅ 原生 MessageModel.BROADCASTING | ❌ 降级为 CLUSTERING | — |
| Pending 认领 | ✅ 原生 rebalance | ✅ 框架虚拟线程每 30s 认领 | — |

**生产用 RocketMQ，本地没 RocketMQ 时用 Redis Stream，连 Redis 都不想装就用 LogOnly（纯日志）。**

---

## 二、配置入口

所有 MQ 开关都在 `youyu.mq.*` 下：

```yaml
youyu:
  mq:
    enabled: true
    backend: log_only          # log_only（默认） | rocketmq | redis_stream
    delay:
      enabled: true            # 延时消息总开关（Redis ZSet 调度器）
      ttl-buffer-seconds: 432000   # Hash 过期缓冲（= ZSet score + 5 天）
      poll-timeout-ms: 300     # ZSet 轮询间隔
      batch-size: 500          # 每轮取多少到期消息
    retry:
      enabled: true            # 消费失败框架重试总开关
    dlq:
      enabled: true            # 死信表写入开关
      table-name: yy_mq_dead_letter
      max-stack-trace-length: 4096   # 死信堆栈截断长度（字符）
    idempotent:
      enabled: true            # 消费端幂等检查（Redis Lua）
      processing-ttl-seconds: 120  # 应高于单条正常消费耗时
      ttl-seconds: 3600        # 已完成消息的去重时间
```

其他配置（**不属于 `youyu.mq.*` 前缀**）：

| 前缀 | 说明 |
|------|------|
| `rocketmq.name-server` | RocketMQ NameServer 地址（生产必填） |
| `spring.application.name` | 框架会自动加到 consumer group 前面防冲突 |
| `youyu.mq.compensation.*` | 补偿任务相关（详见旧版 [MQ消息补偿.md](./MQ消息补偿.md)） |

---

## 三、生产者：YouYuMqTemplate

业务代码唯一注入入口。所有发送方式都支持 topic / tag / key / delayMillis **独立传递**。

### 1. 注入

```java
@RequiredArgsConstructor
@Service
public class OrderService {

    private final YouYuMqTemplate mq;
    // ...
}
```

### 2. 发送 API 一览

| 方法 | 说明 | 适用场景 |
|------|------|----------|
| `send(topic, payload)` | 立即发送，无 tag 无 key | 最简单 |
| `send(topic, tag, payload)` | 立即发送 + tag | 同 topic 下想细分 |
| `sendWithKey(topic, tag, key, payload)` | 立即发送 + tag + key | 需要有序/业务唯一标识 |
| `sendDelay(topic, payload, delayMillis)` | 延时发送（毫秒） | 超时通知、定时任务 |
| `sendDelay(topic, tag, payload, delayMillis)` | 延时 + tag | 同上 |
| `send(SendRequest request)` | 完整参数 | 复杂场景（自定义 headers、tag+key+delay 全齐） |
| `sendAsync(SendRequest request)` | 异步发送，发送和补偿均失败时 Future 异常完成 | 不想阻塞主流程 |

### 3. SendRequest 完整构造

```java
// 完整工厂（推荐用静态工厂，不要自己手动 new）
SendRequest.of(topic, payload)                          // 无 tag/key/延时
SendRequest.of(topic, tag, payload)                     // 带 tag
SendRequest.of(topic, tag, key, payload)                // tag + key
SendRequest.delayed(topic, tag, payload, delayMillis)   // tag + 延时
SendRequest.delayed(topic, tag, key, payload, delayMillis) // 全齐！

// 实际业务代码示例
mq.sendDelay(
    "order_timeout",             // topic
    "cancel",                    // tag（order_timeout topic 下分 cancel / pay_timeout）
    orderId,                     // key（同一订单的超时消息进同一 queue）
    30 * 60 * 1000L              // 30 分钟后投递
);
```

### 4. 发送失败兜底

框架层 `DefaultYouYuMqTemplate` 里有 `handleSendFailure()`：

- 发送抛异常 → **自动写 `yy_mq_message_compensation` 表**
- topic / tag / key / delayMillis **四个独立字段全部落库**（不拼 destination）
- 重发由补偿任务 `MessageCompensationService` 扫描该表 → 重发时原样恢复三个概念（也是用 `SendRequest.delayed(topic, tag, key, body, delay)` 重发的，不会漏 key）

详见 [MQ消息补偿.md](./MQ消息补偿.md)。

### 5. 异步发送

```java
mq.sendAsync(SendRequest.of("order_create", order));
// 返回 CompletableFuture<Void>，异常会被框架日志吞掉但不中断主流程
```

---

## 四、消费者：@MqConsumer（类级）+ @MqHandler（方法级）

类级 `@MqConsumer` 声明「消费组」配置（group / concurrency / 处理策略），方法级 `@MqHandler` 声明「订阅」（topic / tag）。一个类可以写多个 `@MqHandler` 方法，分别订阅不同的 topic/tag。

### 1. 最简写法

```java
@MqConsumer(group = "youyu_order")   // 类级：消费组（框架自动加 ${spring.application.name}_ 前缀）
public class OrderCreateConsumer {

    @MqHandler(topic = "order_create")   // 方法级：订阅 topic
    public void handle(OrderCreateMessage msg) {
        // ✅ 框架自动反序列化（msg 是 JSON 反序列化后的业务类）
        // ✅ 正常返回 = 自动 ACK
        // ✅ 抛异常 = 按 failStrategy 处理（重试 / DLQ / 交给底层）
        // ✅ TraceId 自动在 MDC 里
        orderService.process(msg);
    }
}
```

### 2. 一个类多方法：按 tag 分发

```java
@MqConsumer(group = "youyu_order")   // 一个消费组
public class OrderConsumer {

    @MqHandler(topic = "order-topic", tag = "create")     // 只处理 create tag
    public void handleCreate(CreateMessage msg) { ... }

    @MqHandler(topic = "order-topic", tag = "cancel")     // 只处理 cancel tag
    public void handleCancel(CancelMessage msg) { ... }

    @MqHandler(topic = "order-topic", tag = "timeout")    // 只处理 timeout tag
    public void handleTimeout(TimeoutMessage msg) { ... }
}
```

空串 `tag = ""`（默认值）= 订阅该 topic 下所有 tag。

### 3. 注解全参数

`@MqConsumer`（类级 · 消费组配置）：

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `group` | **必填** | 框架加应用名前缀，一个类一个消费组 |
| `model` | `CLUSTERING` | `CLUSTERING` / `BROADCASTING` |
| `failStrategy` | `RETRY_AND_DLQ` | 见下节 |
| `retry` | `true` | 框架重试开关 |
| `maxRetryAttempts` | `5` | 框架最大重试次数（不含首次） |
| `retryInitialIntervalMs` | `1000` | 首次重试延时（ms） |
| `retryMultiplier` | `2` | 指数倍数 |
| `retryMaxIntervalMs` | `60000` | 单次最大延时（ms），封顶防膨胀 |
| `idempotent` | `true` | Redis Lua 幂等检查（**仅单条消费生效**，批量消费忽略） |
| `concurrency` | `2` | 消费线程并发 |
| `batchSize` | `0` | `> 0` 启用批量模式，Handler 参数必须是 `List<T>`；批量语义见第 6 节（整批、不启用框架幂等/重试） |

`@MqHandler`（方法级 · 订阅配置）：

| 参数 | 默认值 | 说明 |
|------|--------|------|
| `topic` | **必填** | 纯 topic |
| `tag` | `""` | 空 = 订阅该 topic 下所有 tag |

### 4. 消费失败策略 `ConsumeFailStrategy`

| 策略 | 流程 | 适用场景 |
|------|------|----------|
| `RETRY_AND_DLQ`（默认） | 框架 ZSet 指数退避重试 N 次 → 耗尽写 `yy_mq_dead_letter` 表 → ACK | 绝大多数业务，重试失败了先收着不丢 |
| `RETRY_AND_HANDLE` | 框架重试 → 耗尽交给 `ConsumeFailHandler` Bean | 需要自己做告警 / 业务回滚 |
| `RETRY_AND_REJECT` | 框架重试 → 耗尽抛异常给底层 | 依赖 RocketMQ 原生重试 / 让 Redis Stream 消息留 Pending |
| `FAIL_HANDLE` | 不重试 → 直接交给 `ConsumeFailHandler` | 错误不值得重试 |

### 5. 自定义 ConsumeFailHandler

```java
@Component   // 覆盖框架默认实现（默认只打 WARN + ACK）
public class AlertConsumeFailHandler implements ConsumeFailHandler {

    @Override
    public void handle(YouYuMqMessage msg, Exception ex, int retryCount, MqMessageContext ctx) {
        alertService.sendAlert("MQ消费最终失败", msg.topic(), retryCount, ex);
        ctx.writeToDlq(ex);     // 可选写死信表
        ctx.ack();              // 最终 ACK，否则消息会悬挂
    }
}
```

### 6. 批量消费（batchSize > 0）

```java
@MqConsumer(
    group = "youyu_point",
    batchSize = 100               // ⚠️ 关键：> 0 触发批量模式
)
public class PointBatchConsumer {

    @MqHandler(topic = "point_grant_batch")
    public void handle(List<PointMessage> batch) {   // ⚠️ 参数是 List<T>
        pointService.batchGrant(batch);
    }
}
```

**批量消费的语义是「整批」**，这一点必须理解清楚：

| 维度 | 说明 |
|------|------|
| Handler 入参 | `List<T>`，框架把一次拉到的整批消息反序列化成 `List<T>` 一次性交给业务 |
| 成功 | 整批 ACK |
| 失败 | 整批重发，**不做单条精细重试** |
| 幂等 | **框架不做逐条幂等**，业务 Handler 必须自己保证幂等（整批处理时按业务主键去重） |

#### 重试机制：整批重发，交给底层原生重试

批量消费**不走框架的 ZSet 指数退避重试 / 死信表**（那是单条消费的能力），失败时整批交给底层原生重试：

| 底层 | 失败后行为 | 说明 |
|------|-----------|------|
| **RocketMQ** | 整批 `RECONSUME_LATER` | RocketMQ 原生整批重发（默认最多 16 次，耗尽进 RocketMQ 原生死信队列） |
| **Redis Stream** | 整批不 ACK，消息留在 Pending | 60s 后 Pending 认领扫描器整批重投 |

**为什么不能只 ACK 部分 / 只重试部分？**

1. **RocketMQ 原生限制**：`MessageListenerConcurrently`（并发消费）是整批粒度的——返回 `CONSUME_SUCCESS` = 整批全 ack，返回 `RECONSUME_LATER` = 整批全部重发，**没有"只 ack 第 2 条、重发第 3 条"的接口**。
2. **语义一致性**：Redis Stream 底层虽然支持逐条 XACK，但为了和 RocketMQ 行为一致、并符合「批量消费 = 整体处理」的天然语义，框架统一成整批粒度。

> ⚠️ **批量消费的业务 Handler 必须幂等**：整批重发时，本批中已经处理成功的部分会重复执行。
>
> `@MqConsumer.idempotent`（框架 Lua 幂等）**只对单条消费生效，批量消费会忽略它**：框架无法在「整批原子成功」前正确标记单条幂等，处理前逐条 SETNX 反而会在整批重发时误丢消息。

#### 怎么选：批量 vs 单条

- **批量消费**：适合「一批数据整体处理、可以整体重试」的场景（积分批量发放、批量刷新本地缓存）。
- **单条消费**（`batchSize = 0`，默认）：如果需要「每条消息独立重试、独立进死信」，用单条消费。

### 7. 广播消费

```java
@MqConsumer(
    group = "youyu_cache",
    model = MessageModel.BROADCASTING   // 同 group 每个实例都收
)
public class LocalCacheRefreshConsumer {
    @MqHandler(topic = "local_cache_refresh")
    public void handle(CacheRefreshMessage msg) {
        localCache.evict(msg.getKey());
    }
}
```

注意：**BROADCASTING 只有 RocketMQ 原生支持**。Redis Stream 下这个模式会被降级为 CLUSTERING（跨组独立订阅），业务侧需要自己开多个 consumer group。

---

## 五、延时消息

框架统一用 **Redis ZSet** 实现延时，不依赖 RocketMQ 的 18 级固定延时。

### 发送

```java
// 方式 1：sendDelay
mq.sendDelay("order_timeout", orderId, 30 * 60 * 1000L);

// 方式 2：SendRequest.delayed
mq.send(SendRequest.delayed("order_timeout", "cancel", orderId, 30 * 60 * 1000L));
```

### 底层数据结构

- **ZSet key**：`yy:mq:delayed:{backend}:{topic}`，score = 到期时间戳
- **消息 Hash**：`yy:mq:delayed:{backend}:{topic}:msg:{messageId}`，存 payload + 所有 headers
- **活跃 topic Set**：`yy:mq:active_keys:{backend}`，服务重启后恢复用

服务重启后，ZSet + Hash 都有 TTL（默认 5 天缓冲），到期消息不会丢。详见 [MQ组件技术实现.md](./MQ组件技术实现.md)。

---

## 六、消费失败重试（框架内置）

框架的重试走 **Redis ZSet 指数退避**，与 RocketMQ 原生重试解耦。

### 流程

```
业务 Handler 抛异常
    ↓
RetryEnhancer 拦截（按 @MqConsumer.retry 判断是否开启）
    ↓
├─ retry=false → 直接走 failStrategy 非重试分支
└─ retry=true
      ↓
      取当前重试次数 → 计算下次延时（指数退避：1s → 2s → 4s → ...，封顶 maxRetryIntervalMs）
      ↓
      投递到 DelayMessageDispatcher（ZSet 延时队列）
      ↓
      ACK 原消息（告诉底层不用自己重试了）
      ↓
      到期后 buildAutoDeliverer 取出 tag/key/headers → adapter.doSend() 重投原 topic
      ↓
      再次进入 MqConsumerScanner → 再次 Handler → ...
```

### 退避公式

```
delay_ms = min(initialIntervalMs × multiplier^n, maxIntervalMs)
n = 当前重试次数（从 1 开始）
```

默认值：`initialIntervalMs=1000, multiplier=2, maxIntervalMs=60000` → `1s → 2s → 4s → 8s → 16s → 32s → 60s → 60s → ...`

### 和底层重试的关系

- **RocketMQ + RETRY_AND_REJECT**：框架重试耗尽 → 抛异常 → RocketMQ RECONSUME_LATER 走自己的重试（最多 16 次、10s → 2h 间隔）
- **RocketMQ + RETRY_AND_DLQ**：框架重试耗尽 → 写死信表 → ACK → RocketMQ 不会再重试
- **Redis Stream + 任何策略**：框架重试耗尽前，原消息已 ACK 从 Pending 移除；耗尽后由 failStrategy 决定（DLQ/HANDLE/留 Pending）

---

## 七、死信表

消费失败重试耗尽（或 RETRY_AND_REJECT 被底层也耗尽）的消息，由 `DeadLetterService` 写入 `yy_mq_dead_letter` 表；投递失败达到阈值后也会落 `source_type=DELIVERY` 的快照（投递成功后物理删除）。

### 表结构（SQL）

`youyu-framework/sql/mq-dead-letter-table.sql`：

```sql
CREATE TABLE IF NOT EXISTS `yy_mq_dead_letter` (
    `id`                  BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `message_id`          VARCHAR(128)  NOT NULL COMMENT '业务消息ID',
    `service_name`        VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '消费者服务名(spring.application.name)',
    `topic`               VARCHAR(128)  NOT NULL COMMENT '原始Topic',
    `tag`                 VARCHAR(128)  NULL     COMMENT '原始Tag（重放必须带上）',
    `message_key`         VARCHAR(128)  NULL     COMMENT '原始Key',
    `consumer_group`      VARCHAR(128)  NOT NULL COMMENT '消费者组',
    `payload`             TEXT          NOT NULL COMMENT '原始消息体',
    `headers_json`        JSON          NULL     COMMENT '原始headers(JSON格式)',
    `final_retry_count`   TINYINT       NOT NULL DEFAULT 0 COMMENT '耗尽时重试次数（投递失败快照为0）',
    `last_error_message`  VARCHAR(2000) NULL     COMMENT '最后一次异常信息',
    `error_stack_trace`   TEXT          NULL     COMMENT '异常堆栈（截断）',
    `mq_backend`          VARCHAR(32)   NOT NULL COMMENT '来源底层',
    `source_type`         VARCHAR(16)   NOT NULL DEFAULT 'CONSUME' COMMENT '来源类型：CONSUME=消费重试耗尽/DELIVERY=投递失败快照',
    `dead_at`             DATETIME(3)   NOT NULL COMMENT '进入DLQ时间',
    `status`              TINYINT       NOT NULL DEFAULT 0 COMMENT '0=待处理 1=重放成功 2=重放失败 3=已忽略',
    `replayed_at`         DATETIME(3)   NULL     COMMENT '重放时间',
    `replay_by`           VARCHAR(64)   NULL     COMMENT '重放操作人',
    `create_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `update_time`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_service_msg_topic` (`service_name`, `message_id`, `topic`),
    KEY `idx_service_status_dead_at` (`service_name`, `status`, `dead_at`),
    KEY `idx_topic_status` (`topic`, `status`),
    KEY `idx_dead_at` (`dead_at`),
    KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ死信队列表';
```

### 重放死信

死信**没有**自动重放任务（`@Scheduled` 只有补偿表的 `MqCompensationTask`），必须人工重放。

框架已内置运维入口：`AbstractDeadLetterController`（路由 `/mq-dead-letter`，平台员工校验）+
`DeadLetterAdminService`（按 `spring.application.name` 隔离）。各业务服务只留一个薄 Controller：

```java
@RestController
@RequestMapping("/mq-dead-letter")
public class MqDeadLetterController extends AbstractDeadLetterController {
    public MqDeadLetterController(ObjectProvider<DeadLetterAdminService> adminServiceProvider,
                                  OperLogPublisher operLogPublisher) {
        super(adminServiceProvider);
        this.operLogPublisher = operLogPublisher;
    }
    @Override
    protected void publishAudit(String operation, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("order").operation(operation).params(OperLogParams.of(params)).build());
    }
}
```

| 接口（对外 `/api/{svc}/mq-dead-letter/*`） | 权限码 | 说明 |
|------|------|------|
| `GET /stats` | `mqdead:view` | 四态计数（本服务） |
| `POST /page` | `mqdead:view` | 分页筛选（status / topic / keyword / 时间），列表不含消息体 |
| `GET /detail?id=` | `mqdead:view` | 单条详情（含消息体 / headers / 堆栈） |
| `POST /replay?id=` | `mqdead:retry` | 单条重放（立即重投，仅 pending / replay_failed） |
| `POST /replay-all?limit=` | `mqdead:retry` | 批量重放待处理，limit 上限 500 |
| `POST /ignore?id=` | `mqdead:retry` | 标记忽略（保留记录） |
| `POST /delete?id=` | `mqdead:delete` | 删除记录 |

管理端页面在 `运维监控 > MQ 死信`，顶部必选服务下拉（复用 `mqCompensationService` 枚举的网关前缀），
选中后按 `{svc}` 路由到对应服务查询/重放。

重放要点：

- 使用 `sendWithoutCompensation`，失败不会在补偿表里再造一条记录；
- **topic / tag / key 原样保留**。RocketMQ 消费端是 `subscribe(topic, tag)`，丢 tag 会导致消息投出去也没人消费；
- `status=1（重放成功）` 与 `status=3（已忽略）` 不允许再重放；`status=2（重放失败）` 可单条重试。


---

## 八、幂等检查

消费端默认开启（`@MqConsumer.idempotent=true`），框架用 Redis Lua 区分处理中和已完成。处理失败且未可靠移交时释放占位并等待重投。业务仍须按业务主键幂等。

- Key：`yy:mq:idempotent:{backend}:{application}_{group}:{topic}:{messageId}`
- TTL：默认 1h（`youyu.mq.idempotent.ttl-seconds`）
- 命中：直接 `ctx.ack()` 跳过，不进业务 Handler
- 业务自己在 Handler 内部还有二级幂等（比如按订单号唯一约束）则可以关掉省一次 Redis 调用

---

## 九、TraceId 链路

框架在发送端注入 TraceId 到 headers（`DefaultYouYuMqTemplate` 里调 `MqTraceSupport.generate()`），消费端 `MqConsumerScanner` 自动从 headers 恢复到 MDC。日志系统里看到整条链路的 TraceId。

---

## 十、生产前 Checklist

| # | 项 | 说明 |
|---|----|------|
| 1 | ✅ 业务 Producer 全迁 `YouYuMqTemplate` | 不要直接用 RocketMQTemplate |
| 2 | ✅ 业务 Consumer 全迁 `@MqConsumer + @MqHandler` | |
| 3 | ✅ 执行 `yy_mq_message_compensation` 表 SQL | `youyu-framework/sql/mq-compensation-table.sql` |
| 4 | ✅ 执行 `yy_mq_dead_letter` 表 SQL | `youyu-framework/sql/mq-dead-letter-table.sql` |
| 5 | ✅ `rocketmq.name-server` 生产配置 | |
| 6 | ✅ Redis 可用 | 延时 + 幂等 + Pending 认领都依赖 |
| 7 | ✅ `@MqConsumer.retry = true` | 生产建议开启 |
| 8 | ✅ ConsumeFailHandler 默认实现是否需要覆盖 | 默认只打 WARN + ACK |
| 9 | ✅ 补偿任务开关 `youyu.mq.compensation.schedule.enabled` | **默认 false**，要自动重发必须显式打开 |
| 10 | ✅ 消费端幂等 | **必须**。补偿重发是"至少一次"语义 |
| 11 | ✅ 业务代码不要假设 topic 和 tag 是一个东西 | 两个概念独立传递 |
| 12 | ✅ 延时消息 Hash TTL 足够长 | 默认 5 天，业务服务挂了也能恢复 |

---

## 十一、常见问题

### Q1: 发送时 tag / key 会进 message_body 吗？
**不会**。topic / tag / key / delayMillis **四个独立字段**分别传递、分别落库（补偿表的 `topic` / `tag` / `message_key` / `delay_millis` 列）。重发时用 `SendRequest.delayed(topic, tag, key, body, delay)` 完整恢复。

### Q2: 补偿任务默认不跑？
对。`youyu.mq.compensation.schedule.enabled` **默认 false**。要自动重发必须显式开，或者自己接 XXL-Job 调 `MessageCompensationService.execute()`。

### Q3: 延时消息用的是 RocketMQ 的吗？
**不是**。框架统一用 Redis ZSet 实现毫秒级延时，绕开 RocketMQ 18 级固定延时的限制。所以就算生产用 RocketMQ 做立即消息，延时消息也走 Redis。

### Q4: Redis Stream 有什么限制？
- **tag 过滤是应用层做的**：收到后比对 record 里的 `__tag__` 字段
- **key 只存不分区**：key 仅作为记录元数据存进 record 的 `__key__` 字段，暂不做 hash 分片（没有 `{topic}_{hash(key)}` 这种独立 Stream key）
- **Pending 认领**靠虚拟线程每 30s 扫所有已注册 consumer，认领 60s 未 ACK 的消息
- **条目近似裁剪**：写完按 `MAXLEN ~ 10000` 裁剪（`RedisStreamProducerAdapter.STREAM_MAX_LENGTH`）。XACK 只清 Pending 不删条目，不裁剪 Stream 会只增不减。代价是极端情况下可能裁掉尚未消费的旧条目——只影响开发环境，生产用 RocketMQ

### Q5: tag 空串和 null 有区别吗？
对发送端：`null` 和 `""` 都会被框架当成"无 tag"处理。
对消费端：**空串 `""`（`@MqConsumer.tag` 默认值）= 订阅所有 tag**。显式写 tag 字符串才过滤。

### Q6: 消费端怎么拿到 tag / key / TraceId？
框架会把底层消息的 tag / key 都放进 `YouYuMqMessage.headers`（key 是 `__tag__` 和 `__key__`），业务 Handler 不需要关心，框架自动在日志里恢复 TraceId。

### Q7: 补偿任务扫到重试失败的记录，会不会把还在退避时间内的也拉走？
**不会**。扫描 SQL 带 `next_retry_time <= NOW()` 条件，退避未到点的记录不动。`markAsProcessing` 的 CAS 抢占也保证同一记录只被一个实例重发一次。

### Q8: 本地开发没 RocketMQ 也不想装 Redis 怎么办？
`youyu.mq.backend: log_only`。发消息只打日志，不进任何 broker。本地验证业务流程够用，但消费端不会收到消息。

---

## 十二、演进路线

| 待办 | 说明 |
|------|------|
| **Kafka 适配器** | 实现 `MqProducerAdapter` + `MqConsumerAdapter`，业务代码零改动，加 `backend: kafka` 配置即可切 |
| **Micrometer 埋点** | 消息积压、消费延迟、DLQ 写入数、补偿任务执行时间等 Metric |

> 已落地的原待办：Transactional Outbox → 严格模式 `sendStrict`（事务内预写补偿表、提交后发送、成功即删，
> 仅适合低频高价值消息）；运维 Controller Starter → 框架内置抽象基类
> `AbstractMqCompensationController` / `AbstractDeadLetterController`，业务一个 `@RestController` 空子类接入。