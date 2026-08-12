
# JVM 缓存同步机制使用指南（Cache Sync）

## 一、功能说明

多实例部署下，各实例的 JVM 缓存（Caffeine）是彼此隔离的。当某个实例更新/删除数据后，其他实例的本地缓存会产生脏读。本机制用于**多实例 JVM 缓存的一致性同步**：

1. **Redis Stream 承载消息投递**：缓存清理消息写入 Stream，各实例以「消费者组」模式消费，天然支持多实例负载均衡、ACK 确认、失败重试、Pending 认领
2. **Redis ZSet 承载延时消息**：需要延时清理的消息先进入 ZSet（score=到期时间戳），到期后再投递到 Stream，配合批量分布式锁保证多实例并发安全
3. **批量锁保证 at-least-once**：延时消息「先投递、后出队」，实例崩溃不丢消息（最多重复执行一次，清缓存幂等无害）

> 适用场景：本地缓存更新后，通过 `@LocalCacheEvict` 或 `CacheSyncPublisher` 广播清理指令，其他实例收到后清理对应的 Caffeine 缓存。

---

## 二、整体架构

### 1. 核心链路

```
写入操作
   │
   ├─ @LocalCacheEvict(type, subType, cacheKey, delay)
   │        │
   │        ▼
   │   CacheSyncPublisher.publishCacheClean(...)
   │        │
   │        ├─ delay > 0 ────────────────┐
   │        │                            ▼
   │        │                     ZSet 延时队列
   │        │              {prefix}:delayed   (score=到期时间戳)
   │        │              {prefix}:delayed:message:{id}  (HASH详情, 带TTL)
   │        │                            │  延时处理线程到期取出
   │        │                            ▼
   │        └─────────►  Redis Stream  {prefix}:stream
   │                                 消费者组 XREADGROUP
   │                                     │
   │                                     ▼
   │                   各实例 CacheSyncConsumer → CacheCleanHandler.cacheSync()
   │                                     │
   │                                   清空 Caffeine 缓存
   └────────────► 本实例直接执行（@LocalCacheEvict 同步清除本机缓存）
```

### 2. Redis 数据结构

| Key                                         | 类型       | 说明                                                         |
| ------------------------------------------- | ---------- | ------------------------------------------------------------ |
| `{prefixKey}:stream`                      | STREAM     | 缓存清理消息队列，消费者组消费                               |
| `{prefixKey}:delayed`                     | ZSET       | 延时消息 ID 集合，score = 到期时间戳                         |
| `{prefixKey}:delayed:message:{messageId}` | HASH       | 延时消息详情，写入时设置 TTL（防残留）                       |
| `{prefixKey}:delayed:lock`                | STRING(锁) | 延时消息**批量处理锁**，同一时刻仅一个实例处理到期批次 |

### 3. 消息内容（Stream / Hash 字段）

| 字段            | 说明                           |
| --------------- | ------------------------------ |
| `__type`      | 消息类型，用于匹配 Handler     |
| `__subType`   | 消息子类型                     |
| `__cacheKey`  | 需要清理的缓存 Key             |
| `__delay`     | 延时毫秒数（仅延时消息）       |
| `__timestamp` | 发布时间戳                     |
| `__retrySize` | 重试次数（消费失败重投时累加） |
| 其他字段        | 业务透传 metadata              |

---

## 三、快速开始

### 1. 启用配置

```yaml
cache:
  sync:
    enabled: true                # 启用缓存同步（默认 false）
```

所有依赖 `youyu-starter` 的服务均自动生效，无需额外引入依赖。

### 2. 方式一：注解方式（推荐）

在写方法上添加 `@LocalCacheEvict`：

```java
@LocalCacheEvict(type = "user", subType = "info", cacheKey = "user:info:{id}")
public void updateUser(Long id, UserDTO dto) {
    userRepository.update(id, dto);
}
```

- `cacheKey` 支持 SpEL 表达式（基于方法参数）
- `afterTransaction`：默认 `true`，事务提交后广播清理，避免回滚后误清缓存
- `delay`：延时毫秒数，默认 0 立即清理（用于「延迟双删」等场景）

### 3. 方式二：编程方式

```java
@Service
public class UserService {
    private final CacheSyncPublisher publisher;

    // 1. 立即广播清理
    publisher.publishCacheClean("user", "info", "user:info:10086");

    // 2. 延时广播清理（延迟双删）
    publisher.publishCacheClean("user", "info", "user:info:10086", 1000);

    // 3. 事务提交后清理
    publisher.publishCacheClean("user", "info", "user:info:10086", 0, true);

    // 4. 携带业务透传元数据
    Map<String, String> metadata = Map.of("tenant", "t001");
    publisher.publishCacheClean("user", "info", "user:info:10086", 0, metadata, true);
}
```

### 4. 消费端：实现 CacheCleanHandler

```java
@Component
public class UserCacheCleanHandler implements CacheCleanHandler {

    @Override
    public String supportType() {
        return "user";
    }

    @Override
    public String supportSubType() {
        return "info";
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        // 清理本地 Caffeine 缓存
        LocalCacheUtil.remove(cacheKey);
    }
}
```

**Handler 匹配规则**（按优先级）：

| 优先级 | supportType | supportSubType                  |
| ------ | ----------- | ------------------------------- |
| 1      | 精确匹配    | 精确匹配                        |
| 2      | 精确匹配    | `*`（该 type 下所有 subType） |
| 3      | `*`       | 精确匹配                        |
| 4      | `*`       | `*`（全局兜底）               |

多个 Handler 命中时全部执行；匹配结果使用 Caffeine 缓存，避免重复计算。

---

## 四、配置项说明

```yaml
cache:
  sync:
    enabled: false                     # 是否启用（默认 false）
    enable-delayed-handler: true       # 是否启用延时消息处理线程
    delayed-handler-timeout-ms: 2000   # 无到期消息时的轮询休眠时间（毫秒）
    delayed-lock-timeout-seconds: 30   # 延时消息批量锁超时（秒），仅实例崩溃后兜底
    delayed-message-ttl-seconds: 300   # 延时消息详情 HASH 的 TTL（秒），防残留
    prefix-key: "cache:sync"           # Redis Key 前缀
    consumer-group-prefix: ""          # 消费者组前缀（空则用实例 ID 作为组名）
    message-timeout-seconds: 300       # Stream Pending 消息超时，超过则被重新认领
    max-retry: 3                       # 消费失败最大重试次数，超过则丢弃并告警
    batch-size: 10                     # 每次批量消费数量
    block-seconds: 5                   # XREADGROUP 阻塞等待时间（秒）
    max-len: 10000                     # Stream 最大长度（近似裁剪）
    thread-pool-size: 1                # 消费线程数（虚拟线程）
    enable-metrics: true               # 是否上报 Micrometer 指标
    auto-clean-offline-consumers: false # 是否自动清理离线消费者
    offline-consumer-timeout-minutes: 480 # 离线消费者超时（分钟）
    enable-alert: true                 # 是否启用异常告警
```

**注意：**

- `delayed-message-ttl-seconds` 必须大于「最大延时 + 重试周期」，否则未到期的消息详情会被提前清理
- `enable-delayed-handler`：若所有服务共享同一 `prefixKey`，只需一个实例开启（避免重复轮询）；若各服务使用不同 `prefixKey` 隔离，则必须全部开启，否则延时消息无人消费

---

## 五、可靠性设计（多实例 + 崩溃恢复）

### 1. 多实例并发安全

| 环节         | 机制                                                                                                                                 |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------------ |
| Stream 消费  | 消费者组（Consumer Group），消息在组内唯一派发，天然负载均衡                                                                         |
| 延时消息处理 | **批量分布式锁** `{prefix}:delayed:lock`（Redisson），一次网络往返保证同一时刻仅一个实例处理到期批次，避免逐条加锁的网络开销 |
| 消息出队     | 延迟消息处理成功后才`zrem`，配合批量锁保证不被多实例重复取出                                                                       |

### 2. 崩溃恢复（at-least-once）

延时消息的处理顺序为：

```
读 HASH 详情 → 投递 Stream（交付） → 删除 HASH → 移除 ZSET 条目
```

- 崩溃发生在**投递前**：消息仍在 ZSet，锁超时后其他实例接管重投
- 崩溃发生在**投递后、出队前**：消息仍在 ZSet，其他实例重复投递一次——**清缓存幂等，无害**
- 由此保证：任何时刻崩溃，缓存清理消息都不会永久丢失（至少执行一次）

### 3. 残留清理（三层兜底）

1. **正常路径**：投递成功后先删 HASH 再移除 ZSet，无残留
2. **防御分支**：读到「HASH 已不存在」的消息 ID 时，直接清理 ZSet 残留条目
3. **失败兜底**：
   - 重试耗尽（超过 `max-retry`）→ 主动删除 HASH + ZSet 条目并告警
   - HASH 本身带 TTL（`delayed-message-ttl-seconds`），任何异常残留最终被 Redis 自动清理

### 4. 消费失败重试

- 消费异常 → ACK 旧消息 → 带 `__retrySize+1` 重投 Stream → 下次消费重试
- 超过 `max-retry` → 丢弃并告警
- 消费者崩溃 → 消息留在 Pending → 定时任务（30s）超时后 claim 认领，由存活实例继续处理

---

## 六、常见问题

### Q1: 为什么延时消息用 ZSet 而不是 RocketMQ 延时消息？

A: 缓存同步是高频低延迟的内部消息，RocketMQ 延时级别粒度粗（18 级），ZSet 可按任意毫秒精确延时，且与 Stream 消费链路天然衔接，不引入额外中间件依赖。

### Q2: 多实例都启动了延时处理线程，会重复处理吗？

A: 不会。`handlerDelayedMessage` 先抢 `{prefix}:delayed:lock` 批量锁，抢不到的实例直接跳过本轮；且消息在投递成功后才出队，配合幂等清缓存，最多重复一次。

### Q3: 为什么给每条消息加锁不合适？

A: 每条消息一次加锁 = 大量网络往返（Redis 往返 ~ms 级）。批量锁一次往返覆盖整批（最多 50 条），锁 TTL 仅作崩溃兜底，处理完立即释放。

### Q4: 延时消息会丢失吗？

A: 正常情况下不会丢失（先投递后出队）。仅存在「重试耗尽被丢弃」的显式失败路径，该路径会触发告警供人工介入。

### Q5: 缓存清理有延时吗？

A: 立即消息走 Stream 实时消费；延时消息精度取决于 `delayed-handler-timeout-ms`（默认 2s 轮询一次），即到期后最多 2s 内被处理。批量锁竞争时最多额外等待一批处理耗时。

---

## 七、更新日志

### v1.1.0 (2026-08-12)

- ✅ 延时消息改为**批量分布式锁**（Redisson），替代 Lua 原子取后删，一次网络往返处理整批
- ✅ 改为**先投递、后出队**（at-least-once），实例崩溃不再丢失延时消息
- ✅ HASH 详情写入时设置 TTL，杜绝异常残留
- ✅ 重试耗尽主动清理 HASH + ZSet 条目
- ✅ 新增配置 `delayed-lock-timeout-seconds`、`delayed-message-ttl-seconds`
- ✅ 修复 `RedissonDistributedLock` 未被扫描注册的问题（由 `LockAutoConfiguration` 统一注册）
