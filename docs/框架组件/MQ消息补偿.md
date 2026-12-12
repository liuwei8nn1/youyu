# MQ 消息补偿机制使用指南

> 本文聚焦补偿机制本身（状态机 / CAS / 并发控制）；发送 API 的完整用法见 [MQ使用指南.md](./MQ使用指南.md)，底层设计见 [MQ组件技术实现.md](./MQ组件技术实现.md)。

## 一、功能说明

MQ 消息补偿机制用于保证消息的最终一致性：当 MQ 消息**发送失败**时，自动记录到数据库补偿表，再由定时任务扫描并重发（重发**需显式开启**，见「二.5」）。

一句话记住它的边界：**落库是自动的，重发是需要你显式开启的，而框架不给你做页面**——只有"发送抛异常"才会落库（边界见「五、能力边界」）。

> **设计取向：只提供能力 Bean，不提供调用入口**。定时重发默认不跑（需一行配置显式开启），
> 统计/查询/重置都只能注入 Bean 调用，管理页面由业务自己写 Controller 包一层。
> 为什么不"太智能"：见「二.5」开头。

> **能力现状**（与代码逐条核对）

| 能力 | 由谁提供 | 是否开箱可用 | 说明 |
|------|------------|------------|------|
| 发送失败自动落补偿表 | `YouYuMqTemplate`（framework） | ✅ 是 | 注入即用，无需额外配置 |
| 定时扫描并重发 | `MqCompensationJobHandler`（starter，XXL-Job）+ `MqCompensationTask`（可选内置任务） | ⚠️ 生产需启用 XXL-Job | 生产：导入 `common-xxl-job.yaml` 后由调度中心触发 Handler `mqCompensationJob`；本地想自动重发时显式开 `schedule.enabled=true` 用内置任务（检测到 `xxl.job.enabled=true` 时自动跳过） |
| 多次重试 + 指数退避 | `MessageCompensationService` | ✅ 是 | 重发失败留在 `status=0` 并退避（60s→120s→240s），达上限才转 `3` |
| 多实例不重复重发 | XXL-Job 单实例调度 / `DistributedLock` + 逐条 CAS 抢占 | ✅ 是 | XXL-Job 由调度中心保证单实例；内置任务用 `DistributedLock` 决定“谁来跑这一轮”，每条记录处理前还会用 `UPDATE ... WHERE id = ? AND status = ?` 抢一次 |
| "处理中"崩溃回收 | 扫描 SQL + `processing-timeout-seconds` | ✅ 是 | 默认 300s 未结束的 `status=1` 重新纳入扫描 |
| 总开关 | `youyu.mq.compensation.enabled`（默认 true） | ✅ 是 | 置 false 后 Repository/Service/Producer/任务全部不装配 |
| 运维能力（统计 / 分页查询 / 手动补偿 / 重置） | `MqCompensationAdminService`（starter 装配）+ `MessageCompensationService.execute()` | ✅ 是 | 按 `spring.application.name` 自动隔离；业务只需继承 `AbstractMqCompensationController`（见「二.5 方式3」），重放动作写操作日志 |
| 服务归属 | `yy_mq_message_compensation.service_name` | ✅ 是 | 多服务共用一张表时也能区分记录来源，写入由 `DefaultYouYuMqTemplate` 自动补全 |
| 事务级可靠（Transactional Outbox） | `sendStrict` 严格模式（复用补偿表） | ⚠️ 低频场景提供 | 事务内预写 `record_type=1`、提交后自动发送、成功即删；仅适合低频高价值消息（见「三.4 严格模式」） |

### 核心特性

1. **可靠消息发送**：`YouYuMqTemplate` 支持同步/异步/延时发送，**发送失败时**自动记录补偿表
2. **重发要显式开启**：生产用 XXL-Job Handler `mqCompensationJob`（starter 已内置）；本地想自动重发时写 `youyu.mq.compensation.schedule.enabled=true` 使用带分布式锁的内置任务（XXL-Job 开启时内置任务自动让位）
3. **重试策略可配**：表名、最大重试次数、退避基准值、批大小、扫描间隔、回收阈值均可配；退避按 `base * 2^(n-1)` 递增
4. **可观测与可运维**：`MessageCompensationService.execute()` 返回本轮执行结果；统计 / 分页查询 / 重置以 `MessageCompensationAdminRepository` Bean 提供，要页面自己包 Controller
5. **持久层**：基于 MyBatis-Plus 实现（`MybatisMessageCompensationRepository`）；依赖集成方提供 DataSource，且库中已建补偿表

---

## 二、快速开始

### 1. 执行 SQL 初始化脚本

```sql
-- 执行 youyu-framework/sql/mq-compensation-table.sql
CREATE TABLE IF NOT EXISTS `yy_mq_message_compensation` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    `message_id` VARCHAR(100) NOT NULL COMMENT '消息ID（业务唯一标识）',
    `service_name` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '生产者服务名(spring.application.name)',
    `topic` VARCHAR(100) NOT NULL COMMENT 'MQ Topic',
    `tag` VARCHAR(50) DEFAULT NULL COMMENT 'MQ Tag',
    `message_body` TEXT NOT NULL COMMENT '消息体（JSON字符串）',
    `retry_count` INT NOT NULL DEFAULT 0 COMMENT '重试次数',
    `max_retry_count` INT NOT NULL DEFAULT 3 COMMENT '最大重试次数',
    `status` TINYINT NOT NULL DEFAULT 0 COMMENT '状态: 0-待处理, 1-处理中, 2-成功, 3-失败(需人工介入)',
    `error_message` TEXT DEFAULT NULL COMMENT '错误信息',
    `next_retry_time` DATETIME DEFAULT NULL COMMENT '下次重试时间',
    `create_time` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    KEY `idx_status_next_retry_time` (`status`, `next_retry_time`),
    KEY `idx_status_update_time` (`status`, `update_time`),
    KEY `idx_message_id` (`message_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MQ消息补偿表';
```

**建表注意（容易踩）：**

- 补偿表走 MyBatis-Plus，用的是**集成方服务自己的数据源**。哪个服务会用到 `YouYuMqTemplate`，就必须在**哪个服务的库**里建这张表，否则发送失败时会因表不存在而抛异常（消息 + 补偿记录双丢）。
- 索引使用**联合索引**：扫描条件是 `(status=0 AND next_retry_time<=now) OR (status=1 AND update_time<=now-阈值)`，两个分支各用一个联合索引才能走 index merge（脚本已按此建好）。
- 唯一索引 `uk_message_id_topic_tag` 仍是**可选**（脚本里注释着）。注意 `tag` 为 NULL 时 MySQL 认为 NULL 互不相等，唯一约束会失效，因此只有保证 tag 非空才建议放开；**默认语义是"至少一次投递"，消费端必须自己做幂等**（见「五、能力边界」）。

### 2. 添加依赖

在微服务的 `pom.xml` 中添加：

```xml
<dependency>
    <groupId>com.youyu</groupId>
    <artifactId>youyu-starter</artifactId>
</dependency>
```

### 3. 配置 application.yml

#### 生产环境配置

```yaml
# 补偿行为配置（对应 MqCompensationProperties，前缀 mq.compensation）
# 以下全部有默认值，不写也能正常工作；按需覆盖即可
mq:
  compensation:
    enabled: true                          # 总开关（默认 true），false 时整套 Bean 不装配
    table-name: yy_mq_message_compensation    # 补偿表名（默认：yy_mq_message_compensation）
    max-retry-count: 3                     # 最大重试次数（默认：3）
    retry-interval-seconds: 60             # 重试间隔基准秒数（默认：60），第 n 次为 base * 2^(n-1)
    batch-size: 100                        # 每次批量处理数量（默认：100）
    processing-timeout-seconds: 300        # "处理中"记录多久未被完成就重新纳入扫描（默认 300，<=0 关闭回收）
    schedule:
      enabled: false                       # 内置定时任务开关（默认 false！要自动重发必须显式写 true）
      fixed-rate-ms: 60000                 # 扫描间隔（默认 60s）
      initial-delay-ms: 10000              # 启动后首次延迟（默认 10s，避开启动最高峰）
      lock-lease-seconds: 0                # 锁租约秒数（默认 0 = 不传租约，交给 Redisson watchdog 自动续期）

# 注意：框架**没有任何内置 HTTP 运维入口**，也没有 endpoint.* 配置项。
# 统计/查询/重置请注入 MessageCompensationAdminRepository，手动补偿请注入 MessageCompensationService。

# RocketMQ 配置
rocketmq:
  name-server: ${ROCKETMQ_NAME_SERVER:localhost:9876}
  producer:
    send-message-timeout: 3000
    retry-times-when-send-failed: 2
    retry-times-when-send-async-failed: 2

# 数据源配置（Spring Boot 自动配置）
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/your_db?useUnicode=true&characterEncoding=utf8
    username: root
    password: your_password
```

> ⚠️ **`schedule.enabled` 默认是 false**：不显式写 `true`、也不自己接调度时，失败的消息只会躺在补偿表里，不会重发。
> 这是故意设计的（避开多实例无锁并发重发、不替业务偷开 `@EnableScheduling`），理由见「二.5」。
>
> ⚠️ `fixed-rate-ms` / `initial-delay-ms` 是被 `@Scheduled` 以**占位符**方式直接读取的（`youyu.mq.compensation.schedule.fixed-rate-ms`），所以改这两个值只能用配置文件原 key，不能通过 Java 对象间接计算。

#### 本地/开发环境配置

```yaml
# 本地/开发环境：开启 RocketMQ Mock（Mock 的是 RocketMQTemplate，不是补偿机制）
rocketmq:
  mock: true                               # 必须显式设为 true，才会创建 Mock RocketMQTemplate
#  name-server: 127.0.0.1:9876             # 开启 mock 后无需配置真实地址
```

**注意（与代码核对过）：**

- Mock 的触发条件是**显式配置 `rocketmq.mock: true`**（`RocketMQMockConfig` 上是 `@ConditionalOnProperty(name = "rocketmq.mock", havingValue = "true")`）。**不是**"不配 name-server 就自动 Mock"——不配又会走真实 RocketMQ 自动配置，生产环境缺少 name-server 会启动失败。
- 即使配了 `rocketmq.mock: true`，Bean 方法内部还会二次校验当前环境，只有 `local` / `dev` 才返回 Mock 实现，否则抛 `IllegalStateException`。
- **只有 `RocketMQTemplate` 被 Mock**，没有 "Mock YouYuMqTemplate" 这种东西。`YouYuMqTemplate` / `MessageCompensationService` / `MybatisMessageCompensationRepository` 依然是真实 Bean，只是底下的发送动作变成打日志。
- 因为 Mock 情况下发送永远"成功"，所以**本地开发永远不会产生补偿记录**，补偿链路必须靠单测或连真实 RocketMQ 时才能验证。
- 秒杀服务 `application-dev.yml` 里已配 `rocketmq.mock: true`，可作为参照。

### 4. 注入 YouYuMqTemplate 发送消息

```java
@Service
@RequiredArgsConstructor
public class OrderService {

    private final YouYuMqTemplate youYuMqTemplate;

    public void createOrder(Order order) {
        // 1. 执行业务逻辑（保存订单、扣减库存等）
        orderRepository.save(order);

        // 2. 发送 MQ 消息（异步，推荐）；key 用业务唯一标识，消费端靠它做幂等
        String messageId = generateMessageId();
        youYuMqTemplate.sendAsync(
            SendRequest.of("order-topic", "create", messageId, JSON.toJSONString(order)));

        // 或者使用同步发送
        // youYuMqTemplate.sendWithKey("order-topic", "create", messageId, JSON.toJSONString(order));
    }
}
```

### 5. 补偿是如何被触发的（必读）

> **框架只交付能力 Bean，不替你决定什么时候跑**。重发能力由框架提供（`MqCompensationTask`），
> 但它**默认关闭**，需要下面三种方式之一自己接上：

为什么不做成"开箱即自动重发"：

1. **并发风险**：内置任务靠 `DistributedLock` 保证多实例只跑一个，而未引入 Redis 的服务根本没这个 Bean。
   默认开启就等于默认允许"N 个实例去抢同一批消息"（白耗扫描与数据库写），这是很阴的坑；
2. **偷开全局调度**：`@Scheduled` 必须配合 `@EnableScheduling` 才生效。框架默认开启就意味着替每个服务打开了
   全局调度能力，会把业务里其它 `@Scheduled` 方法一并激活；
3. **看不见就不会想**：写一行配置才能开启，开的人就会去读一眼“我该用内置任务还是 XXL-Job”；
   静默默认开启则没人知道线上有个定时任务在跑。

内置任务（开启后）负责四件容易出错的事：

1. **调度开关**：由自动配置类内部的 `@EnableScheduling` 统一开启，不再依赖各启动类自觉（且只在 `schedule.enabled=true` 时引入）；
2. **多实例防重**：存在 `DistributedLock` Bean（引入 Redis 即有）时，以 `waitTime=0` 抢锁，抢不到就跳过本轮；锁 Key 为 `yy:mq:compensation:{spring.application.name}:{table-name}`，含应用名因此共用 Redis 的不同服务不会互相阻塞；**没有 `DistributedLock`（或存在多个实现无法定唯一）时首次执行会打一条 warn**提醒多实例风险；
3. **异常隔离**：一周期内抛出的异常全部兜住并记日志，避免调度线程因一次异常退出后**永久不再执行**；等锁被中断时会**恢复中断标志**，不屏蔽停机信号；
4. **锁不会中途失效**：默认不传租约，由 Redisson watchdog 自动续期，单轮补偿跑多久锁就持多久（进程崩了 watchdog 停续，锁在 30s 后自然释放）；只有显式配了 `lock-lease-seconds > 0` 才用固定租约，此时单轮耗时达到租约会打一条 warn。

#### 当前项目各服务的实际状态

| 服务 | 是否使用 YouYuMqTemplate | 生产触发 | 本地/测试触发 |
|------|------------------------------|----------|----------|
| youyu-seckill / youyu-order | ✅ | XXL-Job `mqCompensationJob` | 按需开 `schedule.enabled=true` |
| auth / user / product / ai / basics | 视是否发送 MQ | XXL-Job `mqCompensationJob` | 按需开 `schedule.enabled=true` |

> 前提检查（两项）：① 该服务的数据库里已建 `yy_mq_message_compensation` 表；② 生产已导入
> `optional:nacos:common-xxl-job.yaml`，并在调度中心按执行器分组配置任务。
>
> 本地不强制自动重发：想跑就开 `schedule.enabled=true`；XXL-Job 开启时内置任务会自动跳过，不会重复执行。

#### 方式1：一行配置开启内置任务

```yaml
youyu:
  mq:
    compensation:
      schedule:
        enabled: true        # 装配内置任务 + 开启 @EnableScheduling（多实例请确认已引入 Redis）
```

单实例部署（或确实不介意重复重发）可以直接开；多实例没 Redis 请改用方式2。

#### 方式2：XXL-Job（生产推荐，starter 已内置 Handler）

starter 已内置 `MqCompensationJobHandler`，各服务 prod 配置已导入
`optional:nacos:common-xxl-job.yaml`。调度中心按**执行器分组**（`spring.application.name`）
各建一个任务即可，Handler 名称 `mqCompensationJob`，无参数。

为什么多个服务注册同名 Handler 不会串服务：

1. 每个服务的执行器 AppName 不同，在调度中心是独立分组，任务只路由到对应服务；
2. `MessageCompensationService.execute()` 内部按 `service_name` 过滤
   （`findPendingCompensations(serviceName, ...)`），即使共用一张补偿表也只重发自己的记录；
3. 线上分库时每个库各有自己的表，这个过滤仍然成立（只是同库内也不会串）。

> 不需要自己再写 `@XxlJob`；如果确实要接其它调度平台，注入 `MessageCompensationService` 调 `execute()` 即可。
> 同时开 `schedule.enabled=true` 也不会重复执行：内置任务检测到 `xxl.job.enabled=true` 时不会装配。

#### 方式3：管理页面（starter 提供运维服务，业务只写薄 Controller）

框架**不内置 HTTP 入口**（鉴权、菜单、路由、响应包装都是各服务自己的事），
但 starter 会自动装配 `MqCompensationAdminService`：它按 `spring.application.name`
**自动隔离**，多服务共用一张补偿表也不会串数据，业务不需要自己拼 serviceName。

| 接口（对外 `/api/{svc}/mq-compensation/*`） | 权限码 | 说明 |
|------|------|------|
| `GET /stats` | `mqcomp:view` | 四态计数（本服务） |
| `POST /page` | `mqcomp:view` | 分页筛选（status / topic / keyword / 时间），列表**不含**消息体 |
| `GET /detail?id=` | `mqcomp:view` | 单条详情（含消息体） |
| `POST /requeue?id=` | `mqcomp:retry` | 单条重放（仅 status=3） |
| `POST /requeue-failed?limit=` | `mqcomp:retry` | 批量重放失败记录，limit 上限 500 |

`{svc}` 是**网关路由前缀**（`auth` / `user` / `product` / `orders` / `seckill` / `ai` / `basics`），不是 Nacos 的 `spring.application.name`；
管理端下拉的服务清单走 `GET /api/auth/common/enums?types=mqCompensationService`。

路由、鉴权、平台员工校验都在基类 `AbstractMqCompensationController` 里，业务侧只留一个子类
（所有业务服务各一份），并按服务名把重放动作写入操作日志：

```java
@RestController
@RequestMapping("/mq-compensation")
public class MqCompensationController extends AbstractMqCompensationController {

    private final OperLogPublisher operLogPublisher;

    public MqCompensationController(ObjectProvider<MqCompensationAdminService> adminServiceProvider,
                                    OperLogPublisher operLogPublisher) {
        super(adminServiceProvider);
        this.operLogPublisher = operLogPublisher;
    }

    @Override
    protected void publishAudit(String operation, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("order")            // 秒杀服务写 "seckill"
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}
```

新服务接入前提：`youyu-basics-sdk` 依赖 + 启动类 `@EnableFeignClients` 声明 `OperLogFeignClient`
（dev 配 `service.url.basics-service`）；不接 basics 时不影响查询/重放，只是审计只留应用日志。
basics 自身是审计落库方，`publishAudit` 用默认空实现，避免 Feign 自调用。

管理端为一个页面（`运维监控 > MQ 补偿`，菜单 scope=1 仅平台），顶部**必选**服务下拉，
选中后按 `{svc}` 路由到对应服务查询/重放。为什么不给每个服务开一个菜单：
菜单数量随服务增长不可控，而补偿是同一套操作，下拉切换成本更低。

约束（`MqCompensationAdminService` 已内置）：

- 批量重放 `limit` 强制夹在 1~500，默认 100；
- 分页查询不取 `message_body`，详情才返回；
- 单条重放只允许 `status=3`（失败/需人工介入），避免把成功记录洗回队列。

> 若业务自定义了 `MessageCompensationRepository` 且没实现 `MessageCompensationAdminRepository`，
> `MqCompensationAdminService` 不会装配（Controller 注入不到 Bean），补上 `implements` 即可。

### 6. 生产端 topic:tag 与消费端 selectorExpression 的对应关系

补偿表里存的是 `topic` + `tag` + `key` + `messageBody`，重发时按 `SendRequest.delayed(topic, tag, key, body, delay)` 独立传回，不做字符串拼接。也就是说：**补偿重发后消息进入的是同一个消费组，只有消费端的订阅表达式不匹配时才会被漏掉**（本项目不会出现，因为 tag 是从表里原样取的）。

| 概念 | 生产端 | 消费端 |
|------|--------|--------|
| Topic | `sendAsync(topic, ...)` 的第一个参数 | `@RocketMQMessageListener(topic = "...")` |
| Tag | 第二个参数，拼在 destination 里（`order-timeout-topic:timeout`）| `selectorExpression = "timeout"` |
| 含义 | 同一个 topic 下的子分类 | **broker 侧的订阅过滤表达式**，默认 `*`（全部） |

- `selectorExpression` 就是 RocketMQ 的订阅过滤表达式，效果相当于 `WHERE tag IN (...)`；支持多 tag：`"create || cancel"`。
- 它是 **broker 侧过滤**，不匹配的消息不会推给消费者（不是拉到本地再丢），所以一个 topic 跑多类业务事件是正常做法。
- 不写 `selectorExpression`（即 `*`）会收到该 topic 下**所有**消息，这时消费端必须自己按消息体里的类型字段分发。
- 参考实例：[OrderTimeoutMessageProducer](../../youyu-order/youyu-order-impl/src/main/java/com/youyu/order/infrastructure/messaging/OrderTimeoutMessageProducer.java) 发 `order-timeout-topic` + tag `timeout`，[OrderTimeoutConsumer](../../youyu-order/youyu-order-impl/src/main/java/com/youyu/order/interfaces/listener/OrderTimeoutConsumer.java) 用 `selectorExpression = "timeout"` 对上。

---

## 三、高级用法

### 1. 自定义 Repository 实现

如果需要使用 MyBatis-Plus 或其他 ORM 框架，可以自定义 Repository 实现：

```java
@Repository
public class CustomMessageCompensationRepository implements MessageCompensationRepository {

    @Resource
    private CustomMapper customMapper;

    @Override
    public void save(MessageCompensationRecord record) {
        // 自定义实现
    }

    @Override
    public void update(MessageCompensationRecord record) {
        // 自定义实现
    }

    @Override
    public boolean markAsProcessing(Long id, int expectedStatus) {
        // 必须是单条带状态条件的 UPDATE，返回“影响行数 > 0”
        return customMapper.claimById(id, expectedStatus) > 0;
    }

    @Override
    public List<MessageCompensationRecord> findPendingCompensations(int limit) {
        // 自定义实现
    }

    @Override
    public MessageCompensationRecord findByMessageId(String messageId) {
        // 自定义实现
    }
}
```

框架检测到自定义 Bean 后不会再创建默认的 MyBatis-Plus 实现。几点注意：

1. **`markAsProcessing(id, expectedStatus)` 是并发防重的最后一道屏障，必须真实实现成 CAS**（`UPDATE ... SET status = 1 WHERE id = ? AND status = ?`）。
   写成“先查后改”或直接 `return true`，多实例下就会同一条消息重发两次。
2. **扫描条件必须包含“待处理 + 退避到点”**。如果只实现单参的 `findPendingCompensations(int)`，`next_retry_time` 会被忽略，退避形同虚设（可能一秒重发几十次）。补偿服务实际调的是双参重载 `findPendingCompensations(int limit, Duration processingTimeout)`，建议覆写它并保证 SQL 形如：
   ```sql
   WHERE (status = 0 AND (next_retry_time IS NULL OR next_retry_time <= now))
      OR (status = 1 AND update_time <= now - processingTimeout)
   ```
3. **不覆写双参重载也可以**：接口给了默认实现（退化为调单参方法），但就丢掉了“处理中超时回收”能力。
4. **想让自己写的运维 Controller 能用统计/明细/重置，需额外实现 `MessageCompensationAdminRepository`**；不实现不会报错，只是那几个扩展方法取不到 Bean，依然可以用 SQL 处理。
5. 自定义 Repository 必须是 **`@Component`/`@Repository` 并被扫到**，否则 `@ConditionalOnMissingBean` 依旧会创建默认实现（可能出现两个 Bean）。

### 2. 自定义表名

在配置文件中指定表名：

```yaml
mq:
  compensation:
    table-name: my_custom_compensation_table
```

表名会直接拼接进 SQL，因此只允许**字母、数字、下划线**；写错（含空格、反引号、分号等）在创建 Bean 时就抛 `IllegalArgumentException`，不会静默把非法字符串带进 SQL。

### 3. 失败回调处理

当补偿记录保存失败时，可以通过回调处理：

```java
messageProducer.sendAsync(
    "order-topic",
    "create",
    messageId,
    JSON.toJSONString(order),
    (sendFail) -> {
        // 处理保存补偿表失败的情况
        log.error("补偿记录保存失败: {}", sendFail.messageId(), sendFail.e());
        // 可以触发告警、回滚业务操作等
    }
);
```

### 4. 严格模式（sendStrict）：事务内预写，提交后发送

#### 解决什么问题

普通发送（事务提交后调用）有一个理论丢失窗口：**事务提交后、`send()` 执行前进程崩溃**——
订单落库成功但消息没发、补偿记录也没写，双丢。该窗口是"毫秒级窗口 × 进程崩溃率"，概率极低；
但对支付结果、库存变更这类绝对不能丢的消息，可以用严格模式把窗口彻底关掉。

#### 用法：在事务内把 `send` 换成 `sendStrict`

```java
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final YouYuMqTemplate youYuMqTemplate;

    @Transactional
    public void paySuccess(Long orderId) {
        paymentRepository.markPaid(orderId);            // 业务变更

        // 预写记录与业务变更同一事务落库；事务提交后自动发送，发送成功物理删除记录
        youYuMqTemplate.sendStrict(
            SendRequest.of("payment-topic", "success", "PAYMENT_SUCCESS_" + orderId, paymentVO));
    }
}
```

#### 它是怎么工作的

1. **事务内**：框架生成 `messageId`、序列化 payload，往补偿表写一条 `record_type=1` 的预写记录，
   `next_retry_time = now + strict-grace-seconds`（默认 5 秒）。业务回滚 → 记录随事务消失，天然无幽灵消息；
2. **提交后**：框架注册的 `afterCommit` 钩子自动执行——CAS 抢占（与补偿任务同一道防重关卡）→ 发送 →
   成功**物理删除**记录；失败复用补偿状态机（未达上限回 PENDING 退避，达到上限 status=3 转人工）；
3. **崩溃兜底**：钩子执行前崩溃 → 记录留在 PENDING，宽限期后由补偿扫描器接管；
   抢占后崩溃 → status=1 由 processing-timeout 回收。两个丢失窗口都被关闭；
   发送严格发生在提交之后，"消费者比事务快、查不到数据"的竞态天然不存在。

#### 使用约束（重要）

- **必须在 `@Transactional` 内调用**，无事务直接抛 `IllegalArgumentException`（API 误用）；
- 每条消息多一次 insert + 一次 delete，且 insert 在业务事务内会**拉长持锁时间**——
  只用于低频高价值消息（支付结果、库存变更），高并发场景用普通 send，别拿它扛吞吐；
- 成功记录被物理删除，"发送成功"不可从补偿表追溯（追溯靠应用日志 / broker 记录）；
- 消费端语义不变：仍是"至少一次"（钩子发送成功、删除失败等极端时序仍可能重复），消费端幂等照做。

#### 配置

| 配置 | 默认 | 说明 |
|------|------|------|
| `youyu.mq.compensation.strict-grace-seconds` | `5` | 预写记录宽限期：`next_retry_time = 提交时刻 + 该值`，宽限期内补偿扫描器不接管，给业务线程"提交后立即发送并删除"留窗口。正确性由 CAS 抢占兜底，该值只减少竞争，不是防重依据 |

#### messageKey 建议

- `message_key` 在补偿表/死信表里**无唯一性约束**，业务想存什么存什么——排查反查时用它定位记录 ID；
- 若消费端用 key 做幂等判重，建议按「事件类型 + 业务ID」粒度生成（`PAYMENT_SUCCESS_123`），
  两个不同事件撞 key 会被消费端误杀；多数场景存业务 ID 即可（topic / tag 已能定位业务）。

---

## 四、注意事项

### 1. 分布式环境下的并发控制

先记住一句：**重发只有在你开了内置任务（或自己接了调度）后才会发生**，`schedule.enabled` 默认 false。

开启后有三层保障，无需业务写代码：

- 单机：`MessageCompensationService.execute()` 用 `synchronized` 保证同一进程内不并发；
- 多实例：内置 `MqCompensationTask` 使用框架的 `DistributedLock`（有 Redis 即存在）抢锁，`waitTime=0`——抢不到直接放弃本轮而不是排队；不传租约，由 **watchdog 自动续期**（`schedule.lock-lease-seconds` 默认 0），因此不存在“任务还在跑、锁先过期”；
- 逐条抢占：真正处理每条记录前，先执行一条 `UPDATE ... SET status = 1 WHERE id = ? AND status = ?`，**影响行数为 0 就跳过**。有锁为什么还要这层？锁只能保证“正常情况下只有一个实例在跑”，一旦出现人为并发（多个调度入口、锁被外部释放、显式配了固定租约且已到期），仍靠这个状态条件保证一条记录只重发一次。

三个边角情况：

1. **未引入 Redis**（无 `DistributedLock` Bean）时退化为“每台实例各自扫描”：同一条记录只会被抢到 CAS 的那个实例重发，其余跳过，代价是重复扫描与多一次失败 UPDATE；仍不能保证 0 重复（见「五、能力边界」的回写失败路径），所以**消费端依旧要幂等**。首次执行会打一条 warn 日志提醒。多实例又没 Redis 时，请不要开内置任务，改用方式2 的分布式调度。
2. **默认不固定租约（watchdog 续期）**，所以不用猜“单轮要跑多久”；但如果把 `lock-lease-seconds` 配成了正数，它必须大于单轮最坏耗时（约 `batch-size × 发送超时`），否则锁会提前失效、其他实例进入（重复重发仍被逐条抢占拦住，代价是白跑一轮扫描）。
   watchdog 的反面代价：进程“僵而不死”（长 GC 停顿、卡在 socket 读）时会一直续期，锁可能长期被占——真担心这种情况再改回固定租约。
3. 如果改用 **XXL-Job** 等分布式调度（保持 `schedule.enabled=false`），由其保证单实例执行，不必再加锁；逐条抢占依旧生效。

### 2. 消息ID的唯一性

确保 `messageId` 在业务上是唯一的，建议使用：

- 雪花算法 ID
- UUID
- 业务唯一标识（如订单ID）

### 3. 补偿表索引

脚本已按扫描语句创建联合索引：

- `idx_status_next_retry_time (status, next_retry_time)`：覆盖"待处理且到点"分支
- `idx_status_update_time (status, update_time)`：覆盖"处理中超时回收"分支
- `idx_message_id (message_id)`：`findByMessageId` 与人工排查用
- `idx_service_status_create (service_name, status, create_time)`：运维页面按服务筛选 + 状态统计
- 主键 `id`；`uk_message_id_topic_tag` 仍为可选（脚本里注释着，开启前请读「五、能力边界」的 NULL 陷阱）

### 4. 监控与告警

可直接采集的三个信号：

1. **结构化日志**：每轮补偿结束固定输出 `MQ 消息补偿任务完成，总数: n, 成功: n, 待下次重试: n, 需人工介入: n, 已被其他实例抢占: n`；最后一项持续大于 0 说明有多个执行者在跑同一批记录（检查是不是多开了调度入口）；
2. **统计方法**：`MqCompensationAdminService.stats()`（或底层 `MessageCompensationAdminRepository.statsByService(serviceName)`），返回四种状态计数与 `hasManualInterventionNeeded`；管理端页面见「二.5 方式3」；
3. **自定义调度时**：`execute()` 返回 `CompensationResult`，可直接推给监控。

建议告警规则：`status=3` 数量 > 0 立即告警；`abandoned`（本轮新增人工介入数）> 0 告警；补偿记录总数持续上涨说明 MQ 长期不可用。

另补一条：**开内置任务后，日志里出现"未检测到唯一的 DistributedLock…每台实例都会扫同一批记录"的 warn 就是一个待处理项**（说明该服务多实例部署却没 Redis）。

当出现大量补偿失败时，先确认 MQ 恢复，再调 `requeueFailed(limit)` 或用 SQL 重置这些记录。

---

## 五、能力边界

### 1. 投递语义是"至少一次"

- 并发重发已由逐条抢占（`markAsProcessing` 的 CAS）兜住，但仍有两种重复来源：补偿表没建唯一索引（`uk_message_id_topic_tag` 在脚本里是注释掉的），以及“**MQ 已发送成功、但把状态改成 2 的回写失败**”——记录留在待处理，下一轮还会重发一次。
- **消费端必须自己按 `messageId` / 业务主键做幂等**。
- 想放开库级唯一键有两个前提：`tag` 保证非空（MySQL 认为 NULL 互不相等，tag 为 NULL 时唯一约束形同虚设）；能接受重复消息被 `INSERT IGNORE` 静默丢弃。注意唯一索引只能防“落库重复”，防不了上面那种重发。

### 2. 普通发送是"发送失败才落库"的补偿；事务性发送请用严格模式 `sendStrict`

- 普通发送：`YouYuMqTemplate` 先直接 `syncSend` / `asyncSend`，**只在抛异常时**写补偿表。
- 普通发送能救"MQ 不可用"，但不救"提交后、发送前应用崩溃"——这是毫秒级窗口 × 进程崩溃率的极端场景，
  默认接受不设防。**不要把普通 send 当作事务性消息使用。**
- 对绝对不能丢的低频消息（支付结果、库存变更），用 `sendStrict`（见「三.4 严格模式」）：
  预写记录与业务**同一本地事务**落库，提交后自动发送，成功即删——等价于用补偿表实现的 Transactional Outbox，
  发送丢失窗口被彻底关闭。

---

## 六、常见问题

### Q1: 补偿仓储用什么持久层？

A: 框架默认实现基于 MyBatis-Plus（`MybatisMessageCompensationRepository`），与业务服务共用同一套 MyBatis-Plus 环境，依赖集成方提供 DataSource；表名可用 `youyu.mq.compensation.table-name` 自定义（经动态表名拦截器替换，未配置时不启用）。无 MyBatis-Plus 环境时请自定义 Repository 实现——业务方自定义 `MessageCompensationRepository` Bean（如基于 JdbcTemplate）即可完全替换默认实现。

### Q2: 补偿任务执行频率多少合适？

A: 内置任务默认 1 分钟（`schedule.fixed-rate-ms: 60000`），**但首先要确认你开了 `schedule.enabled=true`**。
太频繁会增加数据库压力，太慢影响消息实时性。
注意它只是"把到点的记录拿出来重发"，真正的重试时间由 `next_retry_time` 控制（指数退避），所以**把扫描间隔调小并不会让退避变短**。

### Q3: 如何处理超过最大重试次数的消息？

A: 达到上限后记录进入 `status = 3`（不在扫描范围内），并会看到日志关键字 `【需要人工介入】`。处理顺序：

1. 先确认并**修复 MQ 侧问题**（Broker 地址、网络、topic 未创建等），否则重置后仍会失败并重新回到 3；
2. 用 `adminService.stats()`（底层 `statsByService`）看规模、按 `status=3` 分页查 `errorMessage` 定性原因（或直接查库）；
3. 确认恢复后调 `adminService.requeueFailed(N)`（或自己写的 `/requeue` 接口、或直接改库）重置为待处理；
4. **别忘了重发得有人触发**：没开 `schedule.enabled` 也没接外部调度时，重置完依旧不会重发（或手动调一次 `execute()`）。

### Q4: 需人工介入（`status = 3`）的记录怎么重放？

A: 先确认 MQ 已恢复：`status = 3` 意味着已重试到 `max-retry-count`，MQ 本身依旧不可用时，重置后还会回到 3。
确认恢复后，把需要重放的记录放回待处理并重置退避（`requeueFailed(limit)` 就是下面这段 SQL 的封装，**始终带 `limit`**，不要一次唤醒大批消息）：

```sql
-- 方式一（推荐）：注入 Bean 调一行代码（或自己包的管理接口）
-- adminRepository.requeueFailed(100);

-- 方式二：直接改库（先查确认数量，分批带 LIMIT 改）
SELECT COUNT(*) FROM yy_mq_message_compensation WHERE status = 3;
UPDATE yy_mq_message_compensation
SET status = 0, retry_count = 0, next_retry_time = NOW(), error_message = NULL
WHERE status = 3
LIMIT 100;
```

> 如果数量正好等于 `max-retry-count` 次失败（默认 3），说明确实是 MQ 不可用导致，请回到 Q3 的第一步。

### Q5: 补偿机制会影响性能吗？

A: 影响很小：

- 正常发送成功时，无额外开销
- 发送失败时，需要插入一条补偿记录（异步发送不影响主流程）
- 补偿任务定时执行，批量处理，对数据库压力可控

---

## 七、技术架构

### Bean 创建流程

> 两级开关：`youyu.mq.compensation.enabled`（总，默认 true）→ `schedule.enabled`（内置定时任务，**默认 false**）。
> 框架不提供任何 HTTP 入口，也没有 `endpoint.*` 配置。

```
Spring Boot 启动
        ↓
类路径上有 RocketMQTemplate 吗？（@ConditionalOnClass）
   │                                │
   否                               是
   │                                │
   ↓                                ↓
整个 MqCompensationAutoConfiguration 不生效
                                   │
                                   ↓
              youyu.mq.compensation.enabled = false？（默认 true）
                                   │ 是 → 全部不装配
                                   否
                                   ↓
                     需要 SqlSessionFactory（即集成方有 DataSource 且 MyBatis-Plus 已装配）
                                   │
                                   ↓
        ┌──────────────────────────────────────────┐
        │ MybatisMessageCompensationRepository      │  ← @ConditionalOnMissingBean（返回具体类型；自定义表名经动态表名拦截器替换）
        │ MessageCompensationService                │  ← 需存在 RocketMQTemplate
        │ YouYuMqTemplate（DefaultYouYuMqTemplate） │  ← 需存在 RocketMQTemplate
        └──────────────────────────────────────────┘
                                   │
        RocketMQTemplate 本身从哪来？
        ├─ 配了 rocketmq.name-server → rocketmq-spring 创建真实实现
        └─ 配了 rocketmq.mock: true 且环境是 local/dev → RocketMQMockConfig 创建 Mock
                                   ↓
        │
        ├─ schedule.enabled = true（**默认 false**，要写配置才生效）
        │     → 装配 MqCompensationTask + @EnableScheduling
        │     → 任务依赖的 MessageCompensationService 用 ObjectProvider 取（不押在 @Bean 声明顺序上）；
        │       取不到则不装配任务并打 warn
        │     → 锁 Key：yy:mq:compensation:{应用名}:{表名}；无 DistributedLock（或多个实现无法定唯一）时单机执行并打 warn
        │
        └─ schedule.enabled = false（默认）
              → 不装配任何定时入口；需要重发请自己接 XXL-Job 或调 execute()
                                   ↓
┌─────────────────────────────────────────────────────┐
│  业务代码注入                                             │
│  - private final YouYuMqTemplate youYuMqTemplate;       │
│  - 保证一定有值（真实或 Mock）                             │
│  - ⚠️ 重发不会自己跑：开 schedule.enabled 或自己接调度    │
│  - ⚠️ 运维页面自己写 Controller 注入 Bean（见二.5）      │
└─────────────────────────────────────────────────────┘
```

### 消息发送流程

```
┌─────────────────────────────────────────────────────────┐
│                   业务服务层                              │
│  ┌──────────────┐                                       │
│  │ OrderService │                                       │
│  └──────┬───────┘                                       │
│         │                                               │
│         ▼                                               │
│  ┌──────────────────────┐                               │
│  │ ReliableMessageProd. │  ← 发送消息，失败记录补偿表     │
│  └──────┬───────────────┘                               │
│         │                                               │
└─────────┼───────────────────────────────────────────────┘
          │
          ▼
┌─────────────────────────────────────────────────────────┐
│                 框架层 (youyu-framework)                  │
│                                                         │
│  ┌──────────────────────┐    ┌──────────────────────┐  │
│  │ MqCompensationTask   ├───▶│ MessageCompensation  │  │
│  │ (@Scheduled + 分布式锁)│    │ Service              │  │
│  └──────────────────────┘    └──────────┬───────────┘  │
│                                          │               │
│                                          ▼               │
│                              ┌──────────────────────┐  │
│                              │ JdbcMessageCompensa-  │  │
│                              │ tionRepository        │  │
│                              └──────────┬───────────┘  │
│                                         │               │
│                                         ▼               │
│                              ┌──────────────────────┐  │
│                              │   MySQL 补偿表        │  │
│                              └──────────────────────┘  │
└─────────────────────────────────────────────────────────┘
```

---

## 八、业务接入示例：秒杀服务（YouYu-Seckill）

秒杀服务用的是框架补偿机制：重发能力由 `MqCompensationTask` 提供，但**默认不装配**，业务侧不需要写任务类——只需要一行配置（或接外部调度）。

### 1. 接入背景

秒杀的 MQ 发送统一走框架层 `YouYuMqTemplate`，补偿表用统一的 `yy_mq_message_compensation`（建在**秒杀库**），服务内不再有自定义的补偿类与定时任务类。

### 2. 服务配置

秒杀各 profile 实际位置：`youyu-seckill-bootstrap/src/main/resources/application-{dev,prod}.yml`。当前 dev 配置只有：

```yaml
rocketmq:
  mock: true          # 开发环境：不发真实消息，也不会产生补偿记录
```

接入真实 MQ 时的完整参考配置（开关都有默认值，只写需要改的项）：

```yaml
mq:
  compensation:
    schedule:
      enabled: true       # 默认 false，要自动重发必须显式打开（多实例请确认已引入 Redis）
    max-retry-count: 3
    retry-interval-seconds: 60
    batch-size: 100

rocketmq:
  name-server: ${ROCKETMQ_NAME_SERVER:localhost:9876}
  producer:
    send-message-timeout: 3000
    retry-times-when-send-failed: 2
    retry-times-when-send-async-failed: 2

spring:
  datasource:
    url: jdbc:mysql://localhost:3306/youyu_seckill?useUnicode=true&characterEncoding=utf8
    username: root
    password: your_password
```

> 定时补偿任务由框架提供（`MqCompensationTask`）、starter 装配，开启后才会同时引入 `@EnableScheduling`；
> 开关是 `youyu.mq.compensation.schedule.enabled`，**默认 false**。
>
> 秒杀/订单等任何服务的接入清单：**建表 → 注入 `YouYuMqTemplate` → 选定重发触发方式（开 `schedule.enabled` 或接 XXL-Job）**。

### 3. 业务侧发送消息（自动补偿）

```java
@Service
public class SeckillOrderService {

    @Resource
    private SeckillOrderMessageProducer messageProducer;

    public void createSeckillOrder(SeckillOrder order) {
        // 1. 执行业务逻辑（扣减库存、创建订单等）
        // ...

        // 2. 发送 MQ 消息（自动补偿）
        messageProducer.send(
            order.getOrderId(),
            order.getUserId(),
            order.getProductId(),
            order.getQuantity(),
            order.getAmount(),
            order.getActivityId()
        );
    }
}
```

### 4. 生产者对 `YouYuMqTemplate` 是强依赖

`SeckillOrderMessageProducer` 通过构造器注入（`@RequiredArgsConstructor` + `private final YouYuMqTemplate`），**没有降级分支**：拿不到这个 Bean 时服务直接启动失败。
正常情况：只要引入了 `youyu-starter` 且有 `RocketMQTemplate`（真实或 Mock）与 `DataSource`，该 Bean 就会被装配。

### 5. 补偿记录排查 SQL

```sql
-- 待处理（会被下一轮补偿扫到；含退避未到点与超时回收的处理中记录）
SELECT COUNT(*) FROM yy_mq_message_compensation WHERE status = 0;

-- 需人工介入（达最大重试次数，或 MQ 长时间不可用）
SELECT message_id, topic, tag, retry_count, error_message, update_time
FROM yy_mq_message_compensation WHERE status = 3 ORDER BY update_time DESC;

-- 卡在"处理中"且尚未被回收的记录（超过 processing-timeout-seconds 会自动重新补偿）
SELECT * FROM yy_mq_message_compensation
WHERE status = 1 AND update_time < NOW() - INTERVAL 5 MINUTE ORDER BY update_time ASC;

-- 已成功但仍在表里的记录（建议定期清理，见 SQL 脚本末尾）
SELECT COUNT(*) FROM yy_mq_message_compensation WHERE status = 2;
```

> 自己包了运维 Controller 后，上面这些可以用 `adminService.stats()` 与 `pageQuery(status=3)` 代替（见「二.5 方式3」）。

