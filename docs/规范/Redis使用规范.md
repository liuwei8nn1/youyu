# Redis 使用规范

> 覆盖缓存、分布式锁、限流、幂等 token、nonce 的 Key 与用法。
> 组件细节见 [缓存同步](../框架组件/缓存同步.md)、[热Key检测](../框架组件/热Key检测.md)、
> [防重复提交](../框架组件/防重复提交.md)、[接口幂等](../框架组件/接口幂等.md)。

## 一、客户端与序列化

- 统一走 `RedisUtil` / `StringRedisTemplate`，**key 与 value 都是字符串**；
- 结构化数据自己转 JSON 再存（`JsonUtil`），**禁止 JDK 序列化**：跨语言不可读、体积大、改类名就废；
- 不要自己 new `RedisTemplate`、不要改全局序列化器——一处改动会影响所有组件；
- 需要 Redisson 能力（锁、限流）时用框架封装的 `RedisUtil` / `RedisRateLimiter`，
  不直接操作 `RedissonClient`。

## 二、Key 规范

### 格式

```
yy:{域}:{业务}:{标识}
```

| 段 | 含义 | 示例 |
|----|------|------|
| `yy` | 全局命名空间，固定 | `yy` |
| 域 | 组件或服务短名 | `mq`、`sign`、`order`、`user` |
| 业务 | 对象或场景 | `create`、`profile`、`stock` |
| 标识 | 主键 / 版本 / 哈希 | `10086`、`v2`、`9f2c...` |

完整示例：`yy:idempotent:token:youyu-order:order:create:10086:ab12...`。

### 硬规则

1. **Key 常量集中管理**：框架级放 `RedisKeys`，服务级放各自 `key/` 包（product / seckill 已有）；
   业务代码里不写裸字符串拼接。
2. **变量段只用纯数字、UUID 或长哈希**。这是 [热Key检测](../框架组件/热Key检测.md) 能归并的前提：
   `user:zhangsan` 不会被合并，`user:10086` 才会。
3. **不把用户输入原文拼进 Key**：手机号、邮箱、昵称、搜索词都不行——
   隐私、可枚举、特殊字符污染 Key 三宗罪。
4. **Key 长度控制在 128 字节内**，不要把整个 JSON 当 Key。
5. **大小写统一小写**，分隔符只用 `:`。

## 三、TTL

- **默认必须有 TTL**：缓存、幂等 token、验证码、临时状态都该过期。正常业务里 90%+ 的 Key 属于这一类。
- **允许没有 TTL 的场景**，但要同时满足三条，否则按「必须有过期时间」处理：
  1. 集合**有界**：元素会被显式删除/重建，数量可控，不随用户量增长；
  2. 有明确的清理或重建手段：谁删、什么时机删、Redis 内存紧张时怎么办；
  3. 在 Key 常量旁注释原因，并在对应组件文档里登记。
  典型：注册表/元数据、MQ 活跃 topic 集合、需要跨重启保留的开关状态。
- **不要用超长 TTL（如 10 年）伪装永久**：要么明确永久并说明清理方式，要么给真实过期时间。
  长效 TTL 既掩盖意图，又会在某天集体过期。
- 锁必须设租约（见第六节），nonce 的 TTL 必须 ≥ 2 倍时间窗（现状 120s）；
- TTL 尽量加随机抖动（±10%）防雪崩，同一批数据不要同一秒集体失效。
- 不推荐用「永不过期 + 定时任务清理」代替 TTL：清理任务挂了就是内存泄漏。
  真要用，按上面第 2 条把「谁清理、失败怎么办」写清楚。

## 四、读写方式

| 场景 | 正确做法 | 禁止 |
|------|----------|------|
| 批量读 | `RedisUtil.multiGet(keys)` / `opsForValue().multiGet` | for 循环逐个 `get` |
| 批量写 | `pipeline` 或一次 `HMSET` / `mset` | for 循环逐个 `set` |
| 按前缀扫描 | `RedisUtil.scanKeys(...)`（游标分批） | `KEYS *`（阻塞整个实例） |
| 大 Hash 读取 | 按 field 取，或拆分 | `HGETALL` 几万元素的 Hash |
| 计数 | `INCR` / `HINCRBY` | 读出来 +1 再写回 |

**大 Key 判定**：String > 10KB，或集合类 > 1000 个元素。命中就拆分：
按业务维度分片、或把大对象拆成多个小 Key。大 Key 的危害不是存储，是**单次操作阻塞整个 Redis 线程**。

## 五、缓存使用

### 模式

统一 **Cache-Aside**：读缓存 → 未命中查库 → 回填；写库 → **删缓存**（不是更新缓存）。

- 删缓存而不是更新：并发写时「更新缓存」会留下旧值，删除最多多一次回源；
- 读多写少的字典类数据可以本地缓存（Caffeine）+ 热 Key 升级，但必须有失效手段。

### 多实例一致性

改完数据**必须**通过 `CacheSyncPublisher.publishCacheClean(...)` 广播删除：

```java
// 默认 afterTransaction = true：事务提交后才广播
cacheSyncPublisher.publishCacheClean("user", "profile", key);
```

- 不要显式传 `afterTransaction=false`：事务还没提交就通知别的实例回源，
  它们读到的还是旧值，回填后缓存就永久脏了；
- 没发广播 = 其他实例继续用旧缓存，本地测试永远发现不了；
- 缓存 Key 与广播的 `cacheKey` 必须完全一致，建议共用同一个常量方法生成。

### 穿透 / 击穿 / 雪崩

| 问题 | 手段 |
|------|------|
| 穿透（查不存在的数据） | 缓存空值（短 TTL）或布隆过滤器；接口层做参数校验 |
| 击穿（热点 Key 失效瞬间） | 互斥锁回源，或逻辑过期 + 异步刷新 |
| 雪崩（大批同时失效） | TTL 加随机抖动；热点数据本地缓存兜底 |

## 六、分布式锁

统一用 `RedisUtil` 的锁方法（Redisson 实现），不要自己 `SETNX` 手写锁。

| 方法 | 语义 | 适用 |
|------|------|------|
| `attemptInWatchdogLock(key, waitMs, task, defaultVal)` | 不传租约，Redisson watchdog 自动续期（默认 30s 租约、每 10s 续），拿不到返回 `defaultVal` | 耗时不可预估的长任务：AI 流式回答、定时补偿、批处理 |
| `attemptInLock(key, waitMs, leaseMs, task, defaultVal)` | 固定租约，到点强制失效；拿不到返回 `defaultVal` | 有明确耗时上限的限时临界区 |
| `fastAttemptInLock(key, task, defaultVal)` | 只等 1ms，固定 30s 租约 | 防并发重复执行（幂等兜底、定时任务防重入） |
| `loadInLock` / `doInLock` | 阻塞等锁 + 本地 JVM 锁，固定租约 | 缓存击穿回源 |

| 参数 | 规则 |
|------|------|
| Key | `yy:lock:{业务}:{粒度ID}`，粒度必须细到「被争抢的那一行」 |
| `waitTimeInMs` | 0 = 拿不到立即失败（接口场景）；有等待需求再给毫秒数 |
| 租约 | 有明确耗时上限时传 `leaseTime`（`attemptInLock`）；耗时不可预估用 `attemptInWatchdogLock`，靠 watchdog 续期 |
| 释放 | 由 `task` 模板自动 `finally` 释放，且只释放自己持有的锁；任务抛异常时照常释放并向上抛 |

必须遵守：

1. **锁内不做长耗时 / 外部 IO**：不发 MQ、不传文件、不调第三方；锁只包住 DB 写；
2. **锁包住事务，不要事务包住锁**：先加锁 → 开事务 → 提交 → 释放锁。
   反过来的话，锁释放时事务可能还没提交，下一个线程读到旧值；
3. **锁 Key 必须带业务粒度**：`yy:lock:stock:{productId}`，不要 `yy:lock:stock` 一把锁锁全表；
4. **禁止嵌套加锁**（A 锁里再抢 B 锁），死锁风险高；确需多把锁，固定顺序获取。

## 七、限流与幂等

- 限流 Key：`yy:ratelimit:{维度}:{值}`，维度用 `ip` / `user` / `api`；
  网关按 IP 限流时取 `X-Forwarded-For` 的**最后一段**（第一段可伪造）；
- 幂等 token：`yy:idempotent:token:{app}:{scene}:{userId}:{token}`，
  app + scene + userId 三重作用域缺一不可，否则 A 用户的 token 能被 B 用；
- 防重复提交：`yy:antishake:{app}:{prefix}:{identity}:{suffix}`，同样带应用与身份；
- **限流依赖 Redis 时 fail-closed**：Redis 抖动应拒绝而不是放行。匿名公开路径宁可短暂 503，
  也不能在故障期间失去闸门。

## 八、故障降级

| 场景 | 行为 |
|------|------|
| 写路径（下单、扣库存、幂等、nonce） | **fail-closed**：拿不到 Redis 就拒绝，不带病写 |
| 缓存读 | 可回源 DB，但必须限流，防止打穿数据库 |
| 纯通知类（埋点、告警去重） | 可 fail-open，但只打日志，不抛出到主流程 |

禁止：`try { redis.get() } catch { return null; }` 之后当作「缓存未命中」继续跑——
这会把「Redis 挂了」伪装成「数据不存在」，是最难查的一类故障。

## 九、Key 前缀收敛

全部 Key 统一 `yy:` 开头，常量集中在 `RedisKeys`：

| 前缀 | 归属 |
|------|------|
| `yy:mq:*`、`yy:sign:*`、`yy:antishake:*`、`yy:idempotent:*` | 框架组件 |
| `yy:lock:order:{id}`、`yy:lock:stock:{id}`、`yy:lock:user:{id}` | `RedisKeys` 分布式锁 |
| `yy:ratelimit:{api}:{userId}`、`yy:ratelimit:ip:{ip}` | `RedisKeys` 限流 |

新增组件照此格式加常量（`yy:{域}:...`），不要在业务代码里拼裸字符串。
项目未上线，Key 变更不需要双写兼容；但**一次只迁一个组件**，避免大范围 Key 变更和业务改动混在一个提交里。

## 十、检查清单

- [ ] Key 符合 `yy:{域}:{业务}:{标识}`，常量集中管理，没有裸字符串
- [ ] 变量段是数字 / UUID / 长哈希，没有用户输入原文
- [ ] 缓存 Key 有 TTL；没有 TTL 的属于有界集合，已注释原因并有清理手段
- [ ] 批量读写用 `multiGet` / `pipeline`，没有循环单条操作
- [ ] 没有 `KEYS`、没有大 Key、没有对大 Hash `HGETALL`
- [ ] 写库后删缓存并广播 `CacheSyncPublisher`（未显式关闭 afterTransaction）
- [ ] 锁粒度到行、有租约、`finally` 释放、锁内无外部 IO
- [ ] 锁在事务外层，不是事务内抢锁
- [ ] 幂等 / 防重 Key 带 app + 身份作用域
- [ ] Redis 故障时写路径 fail-closed，读路径降级有限流
- [ ] 没有 `catch` 后静默当缓存未命中

---

**最后更新**: 2026-12-02（新建。TTL 改为「默认必填，例外需有界且可清理」；锁的章节号修正）
