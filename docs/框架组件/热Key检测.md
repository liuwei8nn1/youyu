# 本地热 Key 检测使用指南（HotKey）

## 一、功能说明

单机应用中，少量热点 key 占据绝大部分请求，每次都穿透到 Redis，拉高 RT 并把压力集中到单个分片。本组件提供**本地热 key 探测**：按固定窗口统计每个 key 的访问次数，达到阈值后返回「热」判定，调用方据此把 value 升级到 JVM 本地缓存（Caffeine），同时通过 Micrometer 暴露热 key 状态，供 Prometheus 采集。

探测与计数能力在 `youyu-framework`，自动装配在 `youyu-starter`；**JVM 本地缓存由业务自行组织**，组件不提供统一缓存 Bean。

**适用 / 不适用：**

- 适用：读多写少、key 数量有限、访问明显倾斜的业务（如商品详情、用户信息）
- 不做分布式热 key 探测（多实例各自统计，互不跨节点通知）
- 不做自动预热，不保证本地缓存与 Redis 强一致（靠短 TTL + 写时失效兜底）

## 二、快速开始

依赖 `youyu-starter` 的服务默认自动生效，无需额外引入依赖。

配置（均可省略）：

```yaml
hotkey:
  enabled: true            # 默认 true；置 false 关闭热 key 检测
  max-tracked-keys: 100000 # 默认 10 万，最大追踪 key 数
```

注入即用：

```java
@Service
public class UserService {
    private final HotKeyDetector hotKeyDetector;

    public UserService(HotKeyDetector hotKeyDetector) {
        this.hotKeyDetector = hotKeyDetector;
    }
}
```

> 装配条件：`youyu.hotkey.enabled=true` 且容器存在 `MeterRegistry`（actuator 提供）。未引 actuator 的服务会自动跳过装配、不会启动失败；此时若手动注入 `HotKeyDetector` 会因 Bean 缺失而报错，需自行保证该依赖。

## 三、业务侧使用

组件提供两个入口：

- `HotKeyDetector#read(...)`：便捷模板，覆盖下面三种策略，业务侧无需手写 `record` 判断
- `HotKeyDetector#record(key, rule)`：原子探测，仅当三种模板覆盖不了、需要自定义控制流时使用

### 方式一：命中短路（HIT_SHORT_CIRCUIT）

本地命中直接返回，只有 miss 才计数并穿透到 Redis——测「穿透 Redis 的压力」：

```java
@Service
public class UserService {

    private static final HotKeyRule USER_RULE = new HotKeyRule(5, 200);

    private final StringRedisTemplate redisTemplate;
    private final HotKeyDetector hotKeyDetector;

    // 本地缓存自建，TTL 必须 ≤ 窗口长度
    private final Cache<String, String> localCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(3, TimeUnit.SECONDS)
            .build();

    // 构造器注入 redisTemplate、hotKeyDetector

    public String getUser(String userId) {
        String key = "user:" + userId;
        return hotKeyDetector.read(key, USER_RULE, HotKeyStrategy.HIT_SHORT_CIRCUIT,
                () -> localCache.getIfPresent(key),
                () -> redisTemplate.opsForValue().get(key),
                value -> localCache.put(key, value));
    }

    public void updateUser(String userId, String data) {
        String key = "user:" + userId;
        redisTemplate.opsForValue().set(key, data);
        localCache.invalidate(key);      // 写操作主动失效
    }
}
```

### 方式二：命中照常计数（RECORD_ALWAYS）

每次请求都计数（测 key 的总访问热度），TTL 不受窗口约束：

```java
public String getUser(String userId) {
    String key = "user:" + userId;
    return hotKeyDetector.read(key, USER_RULE, HotKeyStrategy.RECORD_ALWAYS,
            () -> localCache.getIfPresent(key),
            () -> redisTemplate.opsForValue().get(key),
            value -> localCache.put(key, value));
}
```

### 方式三：选择性缓存（SELECTIVE_CACHE）

Redis 只放热数据、冷 key 直接穿透到 DB，测「总访问热度 + 冷热分离」：

```java
public Object get(String key) {
    return hotKeyDetector.read(key, USER_RULE, HotKeyStrategy.SELECTIVE_CACHE,
            () -> redis.get(key),
            () -> db.get(key),
            value -> redis.set(key, value));
}
```

- 收益：冷 key 不占 Redis，省一次往返、省内存
- 代价：热 key 升热后的**第一次 Redis 查询必 miss**（冷期从未写入），第二次才命中

### 三种方式怎么选

| 维度 | 方式一 HIT_SHORT_CIRCUIT | 方式二 RECORD_ALWAYS | 方式三 SELECTIVE_CACHE |
| --- | --- | --- | --- |
| 计数含义 | 穿透 Redis 的次数 | 总访问量 | 总访问量 |
| TTL 约束 | 必须 ≤ 窗口 | 无约束 | 无约束 |
| `active.count` | 近似 | 更准确 | 更准确 |
| 适用 | 保护 Redis 免穿透 | 观测总热度 | Redis 只放热数据 |

三种方式的差别本质是「探测点放在哪」：方式一测穿透压力，方式二/三测总访问热度。组件**不绑定 JVM 缓存**——挂在 JVM→Redis 之间保护 Redis，挂在 Redis→DB 之间保护 DB；想保护哪一层，就把 `read` 的 cacheLoader / sourceLoader 分别指向那一层的缓存与底层。

### 三条必须遵守的约定

1. **方式一**的本地缓存 TTL **必须 ≤ 窗口长度**（示例 3s ≤ 5s）——否则计数器会在缓存有效期内静默过期重建，缓存过期后 count 归零、要重新爬坡，出现一段不必要的 Redis 穿透
2. **写操作必须主动 `invalidate`** 本地缓存，否则写后最多读到 TTL 时长的旧值
3. 空值不写缓存：`read` 模板内部已保证 `value != null` 才调用 cacheWriter，不会把空值打进缓存

### 自定义控制流

三种模板覆盖不了的特殊场景，用原子方法 `record` 自行组织：

```java
boolean hot = hotKeyDetector.record(key, USER_RULE);
if (hot) {
    // 自定义读写逻辑
}
```

规则 `HotKeyRule` 校验：`windowSeconds` 取值范围 1~60，`threshold` ≥ 1，越界抛 `IllegalArgumentException`。

## 四、监控指标

| 指标名                      | 类型    | 标签                                | 含义                                                               |
| --------------------------- | ------- | ----------------------------------- | ------------------------------------------------------------------ |
| `hotkey.discovered.total` | Counter | `key.pattern`, `window.seconds` | 热 key「冷→热」转换累计次数，仅首次晋升 +1，持续热 key 不重复累计 |
| `hotkey.active.count`     | Gauge   | 无                                  | 当前活跃热 key 数量                                                |

### 两个指标怎么读

两者回答的是不同问题：`discovered.total` 是 Counter，累加「冷→热」转变事件，只增不减；`active.count` 是 Gauge，反映「此刻有多少个 key 还热着」，可涨可跌。

| 指标                        | 回答的问题                     | 典型用法                                         |
| --------------------------- | ------------------------------ | ------------------------------------------------ |
| `hotkey.discovered.total` | 过去一段时间是否持续冒出新热点 | `rate(...[1m]) > 10` 判「访问突变 / 涌入爆发」 |
| `hotkey.active.count`     | 当前同时活着几个热 key         | `> 1000` 判「热点规模失控 / 内存膨胀」         |

举例：10:00:00 起依次有 `user:1`、`item:5`、`user:2`、`order:8` 四个 key 变热，随后 `user:1` 凉了——

```
discovered.total = 4   ← 只记「发生过」，user:1 凉了不减
active.count     = 3   ← 记「当前存量」，user:1 凉了减 1
```

各服务开启暴露端点：

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus
  metrics:
    tags:
      application: ${spring.application.name}
```

访问 `/actuator/prometheus`，输出示例：

```
hotkey_discovered_total{application="user-service",key_pattern="user:{id}",window_seconds="5"} 128.0
hotkey_active_count{application="user-service"} 7.0
```

### key 归一化

`key.pattern` 标签不会直接用原始 key（否则 `user:12345`、`user:67890` 会各占一条时间序列，10 万用户就是 10 万条，压垮 Prometheus）。组件把 key 中「长得像 ID 的变量段」统一替换为占位符 `{id}`：

| 原始 key                 | 归一化后（监控里看到的值） |
| ------------------------ | -------------------------- |
| `user:12345`           | `user:{id}`              |
| `order:20241016:888`   | `order:{id}:{id}`        |
| `session:a1b2c3d4e5f6` | `session:{id}`           |

替换规则：连续数字、或 8 位以上十六进制串（UUID/哈希）→ `{id}`；其余（前缀等）原样保留。

- 归一化后只知「哪类 key 出现了热 key」，不知具体 ID → 具体 ID 靠日志定位
- 前提：业务 key 命名满足「固定段用英文、变量段用纯数字或长哈希」，否则归并不生效（如 `user:zhangsan` 不会被合并）

### 告警规则

```yaml
- alert: HotKeySpike
  expr: rate(hotkey_discovered_total[1m]) > 10
  for: 2m

- alert: TooManyActiveHotKeys
  expr: hotkey_active_count > 1000
  for: 5m
```

## 五、配置项说明

| 配置                        | 类型    | 默认值     | 说明                                 |
| --------------------------- | ------- | ---------- | ------------------------------------ |
| `youyu.hotkey.enabled`          | boolean | `true`   | 是否启用热 key 检测                  |
| `youyu.hotkey.max-tracked-keys` | long    | `100000` | 最大追踪 key 数，超出按近似 LRU 淘汰 |

内存估算（以默认值计）：

```
探测器 ≈ 10 万 key × ~56 B ≈ 5.6 MB
本地缓存 = 业务自建的 max-size × 平均 value 大小（由业务自担）
```

## 六、常见问题

**Q1：本地缓存与 Redis 最多不一致多久？**
A：本地 TTL 时长。在写操作已主动 `invalidate` 的前提下，最坏情况是写后到下一次失效前读到旧值，上限 = 本地缓存 TTL。

**Q2：`hotkey.active.count` 为什么是近似值？**
A：计数器被淘汰或过期后，活跃集合的清理由 Caffeine 异步触发，存在短暂滞后。对「是否出现大规模热 key」的判断足够。

**Q3：极短瞬时爆发（<1 秒）能探测到吗？**
A：可能漏判。热 key 是持续性现象，秒级窗口对持续热点足够，瞬时尖峰不是本组件的目标形态。

**Q4：`youyu.hotkey.max-tracked-keys` 设太小会怎样？**
A：新 key 挤掉旧 key 后，被挤出的 key 若再次变热会重新计一次「发现」，导致 `hotkey.discovered.total` 虚高、`hotkey.active.count` 短暂抖动。按实际 key 规模放宽并观察即可。