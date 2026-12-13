# AI 模块规划（Roadmap）

> 本文件是 `youyu-ai` 的唯一推进清单。一项完成即把 `[ ]` 改成 `[x]`，并在对应服务文档补实现细节；**不做的事**写在文末，不要在迭代里顺手加。
> 定位：开源脚手架项目，非线上产品。验收标准围绕「别人能跑通、维护者能讲清楚」。
> **产品视角（做什么功能、给谁用、分几期）见 [AI产品功能规划](./AI产品功能规划.md)**；本文只回答「怎么实现」，任务编号 AI-xx 与产品功能 Fx-x 的映射见该文第十二节。

**当前阶段**：Phase 2B 阶段 A（C 端会话地基）—— Phase 0 的 AI-00 / AI-01 / AI-02 / AI-03 / AI-07 已完成；AI-04（额度）/ AI-05（完整降级）/ AI-06（面板）按 2026-12-13 产品重排**降级或后置**，先做 C 端有状态能力。
**最后更新**：2026-12-13

---

## 一、现状（2026-12-13 代码核对，非文档描述）

| 项 | 现状 | 影响 |
| --- | --- | --- |
| 调用方 | 除 `youyu-ai` 自身外，全仓库无一处依赖 `youyu-ai-sdk`、无一处调用 `AiFeignClient` | AI 是孤岛，商品服务的「AI 集成示例」只是文档设想 |
| 调用记录 | `yy_ai_call_record` / `yy_ai_usage_stats` 已建表并有写入：`AiTextApplicationService` 每次调用落账（成功失败都记），`AiUsageStatsTask` 定时重算聚合 | 成本与效果可度量，AI-04 额度、AI-06 指标有了数据源 |
| Token 计量 | 取模型返回的真实 `Usage`（prompt / completion），`estimateTokens()` 已删除；成本按「分/千 token」整数微元计 | 成本账准，可做配额与报价 |
| 默认模型 | `ProviderCatalog` 只认 DB 中 `is_default=1` 的那一个；仅一个可用时它就是默认；多个启用却没设默认直接报配置错误 | 已消除「取 Map 第一个」的不确定性 |
| 配置机制 | `yy_ai_provider_config` / `yy_ai_scene_route` 落库，`ProviderCatalog` + `SceneRouteCatalog` 在内存持有快照，变更走框架 CacheSync 广播（`ai` / `config`，Redis Stream 可靠投递）触发重建；`youyu.ai.providers` 已删除 | 启动不再需要 key，改配置不重启 |
| 能力面 | 仅 polish / generate 两个同步文本接口，**无会话、无状态** | 这是本期的核心缺口：没有会话就没有压缩、画像、工具与检索的挂载点 |
| 数据源 | 与主库同库 `youyu_db`（`application-dev.yml`）；`youyu_ai` 库已废弃 | 单库运维，AI 表可与业务表关联 |
| 密钥 | dev 仍是本地明文（个人项目、仅本机）；API Key 落库为密文 | 开源前需把 dev 密码改环境变量 |

---

## 二、判断基准

任何新增能力先过这三条，不过就不做：

1. **无 Key 不崩、不伪造**：访客 clone 后能启动，AI 功能明确提示「未配置」并给出配置路径，不返回假内容；真实效果靠 README 录屏与评测报告证明。
2. **咬住已有闭环**：只做商品 / 秒杀 / 订单相关的 AI，不做通用聊天。
3. **每层对应一个后端工程问题**：成本、并发、限流、降级、权限、评测，至少能讲清一个。

---

## 三、密钥与配置方案（已定，AI-07 依赖此结论）

### 3.1 结论：DB 是唯一事实源，配置中心退出 provider 配置

`base_url` / `api_key` / `model` / 单价 / 启停 / 场景路由，**全部落 DB**，由管理端页面维护。配置中心只保留一件事：注入根密钥与数据库连接。

| 层级 | 来源 | 职责 | 优先级 |
| --- | --- | --- | --- |
| 调试覆盖 | 环境变量（仅 dev 且显式开启开关） | 临时用自己的 key 跑一次，不写库 | 最高（仅调试） |
| **唯一事实源** | **DB `yy_ai_provider_config`** | provider 的全部运行参数 | **生产唯一来源** |

解析顺序：`dev 调试覆盖 → DB`。两者都没有（或全部禁用）时，AI 接口返回 `AI_NOT_CONFIGURED`，界面展示「去配置」引导；**不存在自动降级到模拟结果的路径**。

### 3.2 为什么 provider 配置该在 DB，而不是配置中心

**它是业务数据，不是运行参数。** 配置中心能做的只有「下发一段文本」，而 provider 配置需要的是：CRUD、启停、全局唯一默认、按场景路由、单价与额度、软删除、变更审计、版本对比。这些用 Nacos 实现等于在 YAML 里手写一个配置管理后台，还得自己补约束和审计。

**改 key 是运营动作。** 换模型、换额度、临时禁用某家，不该走「改配置 → 推 dataId → 等刷新」的链路。页面点一下 + 连通性测试，才是这个场景的正确交互。

**安全上 DB 反而更干净。** 项目已有 `@EncryptedField`（落库密文）、`@Permission`、操作日志三件套；Nacos 的 dataId 权限粒度粗、容易被整份导出或被打进配置快照，明文躺在里面的暴露面更大。

**开源可用性。** 访客不装 Nacos 也能进管理端配一个 key 就用起来；反过来则必须先把 Nacos 跑起来。

### 3.2.1 配置中心只剩一个职责：注入根密钥

`youyu.crypto.master-key` **必须来自环境变量**，不能和密文放同一个库 —— 否则拖库时密文和钥匙一起被拿走，加密等于没加。同理，DB 连接串走 `common-db.yaml`/环境变量。除此之外，AI 服务不再从 Nacos 读任何 provider 配置。

### 3.2.2 启动期依赖（已落地）

改造前是**启动期就把 Client 建好了**：`AiClientConfig#chatClients()` 是 `@Bean`，从 `youyu.ai.providers` 读配置装配 `Map<String, ChatClient>`，要求「启动时就有 key」，与「key 在 DB」直接冲突。现已按下面四条改完（`AiClientConfig` / `AiProvidersConfig` 已删除）：

1. **`ProviderCatalog` 持有配置快照**：Caffeine 懒加载（首次访问回源 DB → 过滤不可用项 → 缓存 `Snapshot`），没有 `@PostConstruct`；广播或管理端写后调 `refresh()` 失效，下次访问重新回源；TTL 10 分钟只是兜底。客户端不在这里构建，由 `SpringAiChatGateway` 按 `provider_code + config_version` 缓存，版本没变就复用（避免每次刷新都新建连接池）。
2. **中和官方 starter 的自动配置**：`spring.ai.model.*` 全为 `none`，官方不再抢 `ChatModel` Bean，也不会在启动时索要 key。
3. **表空可启动，但不伪造**：`init-ai.sql` 只建结构，**不 seed 任何可用 provider**；表空时服务正常启动，AI 接口返回 `AI_NOT_CONFIGURED`，文案由 `messages*.properties` 提供。测试用 `MockChatModel` 放在 `src/test`，生产 jar 里检索不到。
4. **代价与补偿**：启动时多一次全表查询（毫秒级）；管理端「测试连通性」天然完成预热；DB 不可用时 AI 不可用，但 AI 服务本来就依赖 DB 记账，不算新增故障点。

### 3.3 表设计（草案，落地时按 `规范/数据库设计规范.md` 补全字段）

`yy_ai_provider_config` — 提供商实例

| 字段 | 说明 |
| --- | --- |
| `provider_code` | 唯一，如 `dashscope` / `siliconflow` / `deepseek`（`mock` 不进库，只在测试源码里） |
| `display_name` / `type` | 展示名；`openai` / `dashscope` |
| `base_url` / `model` | 接口地址与默认模型 |
| `api_key` | **`@EncryptedField` 落库**，读接口只返回 `sk-****abcd` 掩码 |
| `enabled` / `is_default` | 启停、默认（全局唯一，用唯一索引或服务层保证） |
| `timeout_ms` / `max_retries` | 单实例超时与重试，覆盖全局默认 |
| `input_price_per_1k` / `output_price_per_1k` | 成本核算单价（分为单位，避免浮点） |
| `health_status` / `last_check_time` | 连通性测试结果 |
| `config_version` | 每次变更自增，用于缓存失效与灰度 |

`yy_ai_scene_route` — 场景路由

| 字段 | 说明 |
| --- | --- |
| `scene_code` | `PRODUCT_DESC` / `PRODUCT_QA` / `ORDER_ASSIST` / `DEFAULT` |
| `provider_code` | 主提供商 |
| `fallback_code` | 降级提供商，可空 |
| `model_override` / `temperature` / `max_tokens` | 场景级参数覆盖 |
| `daily_quota` | 场景级日额度，空则继承全局 |

`yy_ai_call_record` — 调用明细（AI-03 已落地）

| 字段 | 说明 |
| --- | --- |
| `request_id` | 唯一键，一次调用一个 UUID |
| `user_id` / `scene_code` / `provider_code` / `model` / `call_type` | 归属与路由结果；匿名调用 `user_id=0`（唯一索引里 NULL 不相等，所以不用 NULL） |
| `prompt_tokens` / `completion_tokens` / `total_tokens` | 模型返回的真实 usage，取不到时记 0，不估算 |
| `cost_micros` | 整数微元（1e-6 元），`(prompt×输入单价 + completion×输出单价)×10` |
| `status` / `error_code` | 1 成功 / 0 失败；失败时记异常码 |
| `processing_time_ms` / `trace_id` | 耗时、链路 id |
| `request_content` / `response_content` | TEXT，默认不写，开启后按 `youyu.ai.call-log.content-max-length` 截断 |

`yy_ai_usage_stats` — 日聚合（派生数据，可随时重算）

| 字段 | 说明 |
| --- | --- |
| `user_id` + `scene_code` + `stat_date` | 唯一键，聚合维度 |
| `call_count` / `success_count` / `fail_count` | 调用量 |
| `prompt_tokens` / `completion_tokens` / `total_tokens` | token 汇总 |
| `cost_micros` / `total_processing_time_ms` | 成本与耗时汇总 |

聚合触发是 `interfaces/task/AiUsageStatsTask` 的 `@Scheduled`，每次重算「今天 + 昨天」，先删后插，天然幂等；不做增量累加，避免漏算/重算对不上。任务只做调度，核心逻辑在 `AiUsageStatsApplicationService#rebuildRecent()`；触发属「协议」层（以后可能是 xxl-job、HTTP、MQ），所以放 `interfaces/task` 而不是 `/internal` 的服务间契约。默认启动 60s 后首跑、之后每 5 分钟（`youyu.ai.usage.rebuild-initial-delay-ms` / `rebuild-interval-ms`）。

### 3.4 生效机制（已落地）

1. 管理端保存 → 写库（`api_key` 加密）→ `config_version + 1`。
2. 调 `CacheSyncPublisher.publishCacheClean("ai", "config", "ai:config")` 发一条缓存同步消息；框架的 CacheSync 消费者（Redis Stream + 消费者组 + ACK/重试）投递到本服务，`ProviderCatalog` 与 `SceneRouteCatalog` 各自实现 `CacheCleanHandler`，收到后失效自己的 Caffeine 快照（下次访问回源）；客户端由 `SpringAiChatGateway` 按版本惰性重建，未变的 provider 不重建。
3. 不再自建 Redis 发布订阅、不再有 60s 轮询兜底——可靠性由 CacheSync 组件负责；也不针对 Redis 宕机做额外降级，Redis 挂了业务整体不可用，AI 不是特例。
4. 本机实测（2026-12-13）：启动日志可见 3 个 `CacheCleanHandler`（含 `providerCatalogImpl` / `sceneRouteCatalogImpl`，`ai:config`）；`XADD cache:sync:stream` 发一条 `__type=ai __subType=config` → 日志同一秒出现「收到缓存同步消息 [ai:config]」并完成两个快照重载。目标「10 秒内生效、不重启」达成。

### 3.5 安全红线

- 密钥只加密落库，任何读接口不得回显明文；列表只给掩码 + `hasApiKey` 布尔。
- 主密钥 `youyu.crypto.master-key` 只能经环境变量注入，**禁止与密文同库、禁止提交仓库**。
- 配置读写接口必须挂 `@Permission`（权限码如 `ai:provider:update`），写操作走操作日志。
- 密钥禁止出现在日志、异常堆栈、测试桩响应、前端 sourcemap 中；异常信息统一脱敏。
- 连通性测试只发 `max_tokens=1` 的最小请求，避免被当成免费额度刷。

### 3.6 接口（已按此落地，路径与前缀见「快速参考」）

草案原写的是 `/admin/ai/providers/{code}` RESTful 风格，落地时改成与仓库其它管理端一致的「单段动作 + 查询参数」写法
（`/provider/list`、`/provider/set-default?id=` …）；注意网关是 `Path=/api/ai/**` + `StripPrefix=2`，
Controller 上只写 `/provider`，`/ai` 是网关前缀，写进 `@RequestMapping` 会 404。鉴权与网关前缀沿用现有约定，避免为一处新造一套 URL 风格：

```
GET    /provider/list                    列表（掩码）
GET    /provider/detail?id=              详情
POST   /provider/create                  新增
POST   /provider/update                  修改（key 传空表示不改；启停也是它，enabled 字段）
POST   /provider/set-default?id=         设为默认
POST   /provider/test?id=                连通性测试
POST   /provider/delete?id=              删除（被路由引用时拒绝）
GET    /scene-route/list                 场景路由
GET    /scene-route/scenes               场景下拉
POST   /scene-route/save                 新增/修改路由（id 空 = 新增）
POST   /scene-route/delete?id=           删除路由
GET    /usage?from=&to=                  用量与成本汇总（未做，属 AI-06）
```

---

## 四、任务清单

### Phase 0 · 地基（先做，做完再谈业务）

#### [x] AI-00 清理与基线
- **目标**：把现状里的事实性坑填平，给出可对比的起点。
- **改动**：
  - `application-dev.yml` 数据库密码改为环境变量 + 本地覆盖文件（开源前必做）。
  - 移除 `youyu.ai.providers` 与 `spring.ai.dashscope` 两套配置：官方 starter 用 `spring.ai.model.chat=none` 中和掉自动配置，自建配置类整体删除（后续由 DB 取代）。
  - `init-ai.sql` 只建表结构，**不 seed 可用 provider**（避免把假数据当默认）。
  - README 增加「AI 模块在没有 Key 时的行为」一节：能启动、功能不可用、去哪配。
- **验收**：`grep` 不到明文密码；不配任何 key 能启动，AI 接口返回 `AI_NOT_CONFIGURED` 而非伪造内容；不再有两个 `ChatModel` Bean 竞争。
- **依赖**：无 · **预估**：0.5–1 人日
- **完成情况（2026-12-13）**：`AiClientConfig` / `AiProvidersConfig` 已删除；`youyu.ai.providers` 段移除；`init-ai.sql` 重写为 4 张表且不 seed；表空启动 + `AI_NOT_CONFIGURED` 已实测（`code=400001`，中文文案来自 `messages_zh_CN.properties`）。dev 数据库密码按决定保留明文（仅本机）。

#### [x] AI-01 提供商注册表与场景路由（懒加载）
- **目标**：消灭「取 Map 第一个」和「启动期就要 key」，模型选择可配置、可解释。
- **改动**：`ProviderCatalog`（`provider_code → AiProviderConfig`，内存快照 + 原子替换）；`SceneRoutePolicy`（`scene → provider + 参数覆盖`，纯规则）；`ChatGateway` / `SpringAiChatGateway`（构建并缓存 ChatClient，按 `config_version` 惰性重建）；默认 provider 取 DB 中 `is_default` —— 仅一个启用时它即默认，多个启用但未设默认则报配置错误，零个启用则返回 `AI_NOT_CONFIGURED`。
- **验收**：单测覆盖「表空 → 启动成功、调用返回 `AI_NOT_CONFIGURED`」「场景未命中 → 走 DEFAULT」「路由指向不存在 code → 明确异常」「修改配置后旧实例不再被取用」。
- **依赖**：AI-00 · **预估**：1.5–2 人日
- **完成情况（2026-12-13）**：`ProviderCatalog`（Caffeine 懒加载快照 + 广播失效）、`SceneRouteCatalog`（同套路）、`SceneRoutePolicy`（场景 → DEFAULT → 默认提供商三级回落，纯规则）、`SpringAiChatGateway` + `ChatClientFactory` / `OpenAiChatClientFactory`（唯一持有 `ChatClient` 的适配层，按 `config_version` 缓存客户端）。刷新入口：框架 CacheSync 广播（`type=ai` / `subType=config`，两个快照持有者各自实现 `CacheCleanHandler`）。**同日分层归位**：`AiTextServiceImpl`（原 `infrastructure/external/adapter`）迁为 `application/service/AiTextApplicationService`；`ProviderRegistry` / `SceneRouter` 收敛为 `domain/service` 的 `ProviderCatalog` / `SceneRouteCatalog` / `SceneRoutePolicy` + `external/adapter/chat` 适配器，纠正「业务代码堆在 external」的问题（口径见 `docs/架构/DDD分层.md`「框架接口不是分层依据」）。入参校验走项目自研 `@CheckForm` + `implements Form`（`AiGenerateRequest` / `AiPolishRequest` 的 `validate()` 抛 `ValidateException`，Controller 只加 `@Valid`），文案键集中在 `youyu-ai-api` 的 `AiI18nKey`；DTO 不再写 `@Schema`，描述由 javadoc + therapi 生成。一个偏离原描述的细节：**启动不预热**，首次调用才回源 DB——表只有几十行，预热只是把一次查询提前，收益不抵复杂度。**同日二次收尾**：`ChatGateway` 从 `domain/service` 挪到 `domain/repository`（与 `order` 的 `PaymentGateway` 同构，`domain/service` 只留业务规则）；删掉单实现的 `AiTextService` 用例接口，`AiApplicationService` 直接调 `AiTextApplicationService`（它原来还是「领域定义端口、应用层实现」，项目里没有这种先例）。

#### [x] AI-02 Mock ChatModel（仅测试作用域）
- **目标**：单测不花钱、不依赖网络、能注入故障；**不进入生产装配，不作为产品默认行为**。
- **改动**：
  - `MockChatModel` 实现 Spring AI `ChatModel`，确定性输出 + 固定 `usage`；放在 `src/test`（或 `@Profile("test")` 且从生产包排除）。
  - 支持故障注入：正常 / 超时 / 抛异常 / 限流，用于验证重试、降级顺序与熔断。
  - 生产配置不提供 mock 选项，界面无「模拟模式」开关；未配置即不可用。
- **验收**：`mvn test` 全程无网络、无 Key；单测能断言重试次数、降级顺序、熔断打开；打出的 jar 中检索不到 `MockChatModel`。
- **依赖**：AI-01 · **预估**：1 人日
- **完成情况（2026-12-13）**：`src/test/java/com/youyu/ai/support/MockChatModel.java` 实现 `call` / `stream` 并记录最后一次 `Prompt`；`youyu-ai-impl` 加 `spring-boot-starter-test`（test 作用域）。分层归位后单测 21 条全绿（`AiTextApplicationServiceTest` 5 / `SceneRoutePolicyTest` 4 / `ProviderCatalogTest` 6 / `SceneRouteCatalogTest` 2 / `SpringAiChatGatewayTest` 3 / `AiConfigConverterTest` 1），全程无网络无 Key。`jar tf` 确认生产包中没有 `MockChatModel`。故障注入（超时 / 异常 / 限流）尚未做，等 AI-04 重试与降级真正落地时一起补，否则现在写了也没消费者。

#### [x] AI-03 真实用量与成本账
- **目标**：从「字符数估算」变成「模型返回的真实 token + 可核对成本」。
- **改动**：
  - 用 `ChatResponse.getMetadata().getUsage()` 取 prompt / completion / total tokens，删除 `estimateTokens()`。
  - 落 `yy_ai_call_record`：补 `request_id`、`provider_code`、`scene_code`、`model`、`prompt_tokens`、`completion_tokens`、`cost_micros`、`status`、`error_code`、`trace_id`；**请求/响应正文脱敏后截断存储，可配置关闭**。
  - `yy_ai_usage_stats` 按 `user × scene × date` 聚合，由 `interfaces/task` 的定时任务触发（不阻塞主调用）。
  - 成本 = `prompt_tokens × 输入单价 + completion_tokens × 输出单价`，整数分存储。
- **验收**：单测断言成本计算零误差；一次真实调用后库里有一条记录且 token 与模型返回一致；管理端能按天查总量与金额。
- **依赖**：AI-01、AI-07（单价字段）· **预估**：2 人日
- **完成情况（2026-12-13）**：
  - 表：`yy_ai_call_record`（21 列，唯一键 `request_id`，索引 `idx_user_time` / `idx_scene_time` / `idx_create_time`，`BaseDO` 物理删除）、`yy_ai_usage_stats`（唯一键 `user_id + scene_code + stat_date`，同样是 `BaseDO` —— 派生数据可整段重算，不留逻辑删除）。
  - 代码：`domain/model`（`AiCallRecord` 值对象）+ `domain/repository`（两个仓储接口）、`infrastructure/persistence`（DO / Mapper / Converter / RepositoryImpl）、`AiUsageStatsApplicationService`（重算 today + yesterday，先删后插保证幂等）+ `interfaces/task/AiUsageStatsTask` 的 `@Scheduled` 触发（非 `/internal` 端点）；`AiTextApplicationService` 改为从 `Usage` 取真实 token，记账失败只打日志不影响用户请求。
  - 单价口径：两列单位都是「分 / 千 token」，`cost_micros = (prompt × 输入单价 + completion × 输出单价) × 10`，**整数微元**（1 微元 = 1e-6 元），不是分——比原计划更细一档，避免小额调用全被抹成 0。
  - 验证：单测 15 条全绿（含成本 454500 微元断言、失败也记账、记账失败不影响调用）；本机假端点实测 `POST /internal/ai/generate` 返回 `tokensUsed=168`，库里 `prompt_tokens=123 / completion_tokens=45 / cost_micros=454500`；再触发一次聚合后聚合表出现 `call_count=2 / success=1 / fail=1 / total_tokens=170 / cost_micros=480000`（两条合成记录）。`AiUsageStatsTask` 首跑实测（13:51:15 起、13:51:16 完成，重算 2026-12-13 与 2026-12-12）。
  - 一个环境坑：`spring-ai-openai` 带 okhttp 4.12.1（okio 3.6.0），`opentelemetry-exporter-sender-okhttp` 带 okhttp-jvm 5.3.2（要 okio 3.16+），两者类名相同，运行时抛 `NoSuchMethodError: Okio.socket`。根 pom 统一把 `okio-jvm` 抬到 3.16.4 解决（okhttp 4 向后兼容 3.16 的 okio）。

#### [ ] AI-04 配额与限流（后置，与 AI-17 同批）

> **2026-12-13 调整**：C 端本期必须登录，没有匿名入口；三层额度的真实消费方是 AI-17。本任务**不占 A–E 阶段时间**，等对外开放匿名或需要控成本时再做。

- **目标**：成本可控，滥用可挡。
- **改动**：Redis 日额度（用户级 / 场景级 / 全局级三层，取最严）；超限返回 `AI_QUOTA_EXCEEDED` 而非 500；额度变更即时生效；复用框架现有 Redis 限流组件，不另造轮子。
- **验收**：并发打满额度时只有允许的请求通过；跨实例计数一致；次日自动重置。
- **依赖**：AI-03、AI-17 · **预估**：1–1.5 人日（后置）

#### [ ] AI-05 超时、重试与降级链（只保留最小内核）

> **2026-12-13 调整**：完整版（Sentinel 熔断 + 多级 fallback）**后置**。A–E 阶段只做三件，缺了请求会挂死：
> 1. 连接超时 / 读取超时分开（消费 `yy_ai_provider_config.timeout_ms`）；
> 2. 失败返回 `AI_UNAVAILABLE`，**绝不返回伪造内容**；
> 3. 一次 fallback：切到 `yy_ai_scene_route.fallback_code` 指向的 provider，仍失败则报错。
>
> 这三件不叫「降级链」，叫「请求别挂死 + 用户看得懂错误」。流式（AI-14）的中途失败由它自己的 `event: error` 处理，不需要等这一项。

- **完整版改动（后置）**：仅对幂等的 5xx/超时重试，最多 N 次；熔断复用 Sentinel；降级次数进指标。
- **验收（最小内核）**：模型不回包时 10 秒内返回 `AI_UNAVAILABLE`；fallback 生效时调用记录里能看到切过的 provider；界面不出现伪造内容。
- **依赖**：AI-01 · **预估**：最小内核 0.5 人日；完整版再 1 人日（按需）

#### [ ] AI-06 指标与可观测（压缩版）

- **目标**：能拿出可信的「AI 调用大盘」，并作为 A–E 阶段每次改动的验证依据。
- **改动（4 个指标）**：`ai_call_total{provider,scene,status}`、`ai_latency_seconds`、`ai_tokens_total{type}`、`ai_cost_micros_total`；日志带 `trace_id` + `config_version`。
- **不做**：Grafana 面板（有真实流量再画）、`ai_fallback_total`（等 AI-05 完整版）。
- **验收**：`/actuator/prometheus` 能看到上述 4 个指标，数值与 `yy_ai_call_record` 对得上。
- **依赖**：AI-03 · **预估**：0.5 人日

#### [x] AI-07 管理端「AI 提供商配置」页面（2026-12-13 完成）
- **目标**：把 3.3 的方案落地成可点的界面。
- **改动**：按 3.6 接口实现后端（密钥 `@EncryptedField`、掩码回显、`@Permission`、操作日志）；前端 `youyu-admin` 新增菜单与页面（列表 / 编辑 / 测试连通 / 切默认 / 启停）；场景路由与额度同页。
- **验收**：新增一个 provider 后 10 秒内生效、无需重启；全表 `api_key` 列均为密文；无权限用户 403；每次修改有操作日志；页面上永远看不到明文 key。
- **依赖**：AI-01、AI-02 · **预估**：3–4 人日（前端占一半）
- **完成情况（2026-12-13）**：
  - 后端 `/ai/provider` 七个端点 + `/ai/scene-route` 四个端点，权限码 `ai:provider:*` / `ai:route:*`，全部 `@Permission(userType = UserType.STAFF)`；请求走 `@CheckForm` + `Form`，文案中英双份。
  - 写路径统一「落库 → CacheSync 广播（`ai` / `config` / `ai:config`）→ 操作日志」，dev 关掉 cache-sync 时退化为直接刷新注册表。
  - 业务规则：编码唯一、默认唯一、停用不可设默认、被路由引用不可删、删路由回落默认；连通性测试真打一次模型并回写 `health_status` / `last_check_time`。
  - 前端：平台运营 → AI 模型配置（`/platform/ai-provider`，组件 `platform/aiProvider/index`），两个页签（提供商 / 场景路由），`vue-tsc` 与 `vite build` 均通过；菜单种子 id 160–168 已进 `youyu-auth/sql/init-auth.sql`（scope=1，平台超管/平台运营默认授权）。
  - 实跑：本地 auth(9001) + ai(9010) + 假 OpenAI 服务（18080），新增/编辑/设默认/测试/删引用保护/场景路由全部按预期；`/internal/ai/polish` 走 `PRODUCT_DESC`、`/internal/ai/generate` 走 `DEFAULT`，调用账落 `yy_ai_call_record`（tokens 与模型返回一致）。

---

### Phase 1 · 业务闭环

#### [ ] AI-08 商品文案生成闭环（最小版 + RAG 语料生产）

> **2026-12-13 调整**：定位从「运营提效」改为「给 RAG 生产干净语料」。先只做最小闭环，模板版本与人工发布后置。

- **目标**：管理端能「生成 → 改两个字 → 保存到商品」，且结果带结构（卖点 / 参数 / 适用场景），可直接进知识库。
- **改动（最小版）**：一个生成接口 + 一个保存接口；Prompt 模板先用代码常量（DB 版本号后置）；要求模型输出 JSON 并按 schema 校验，失败重试一次后转人工。
- **不做（后置）**：模板版本管理（F1-2）、内容校验与发布门禁（F1-3）、历史回滚。
- **验收**：管理端完成一次生成并成功落库；JSON 不合法时不写入脏数据。
- **依赖**：AI-07 · **预估**：1–1.5 人日

#### [ ] AI-09 内容安全与人工确认
- **目标**：AI 产出不直接对外，可追溯、可拦截。
- **改动**：敏感词 / 违禁词 / 长度 / 格式校验；生成内容默认 `draft` 状态，必须人工发布；记录 prompt 版本、模型、操作人。
- **验收**：命中敏感词的内容无法发布并给出原因；每次发布可在日志里追到「谁、用哪个模型、哪版 prompt」。
- **依赖**：AI-08 · **预估**：1.5 人日

#### [ ] AI-10 SDK 与缓存改造
- **目标**：缓存不返回错误结果，不跨配置串味。
- **改动**：缓存 key 加入 `provider + model + config_version + prompt 版本`；失败不缓存；超时与降级开关可配置；暴露 `clearCache` 运维入口。
- **验收**：切换默认模型后旧缓存不再命中；失败调用 100% 不落缓存。
- **依赖**：AI-01、AI-07 · **预估**：1 人日

---

### Phase 2 · 知识库与只读工具（核心能力）

#### [ ] AI-11 商品知识库 RAG
> **2026-12-13 定稿选型：嵌入式 Lucene 10**。不引 Milvus / ES / Qdrant，不新增任何容器。索引目录 `data/ai-index/knowledge/`（gitignore），MySQL `yy_ai_knowledge_chunk` 是唯一真源，索引随时可重建。
> 测试用 `ByteBuffersDirectory`（堆内存、不落盘），生产用 `MMapDirectory`，同一份代码只换 `Directory` 实现。

- **目标**：能回答「这个商品和竞品差在哪」这类需要检索的问题。
- **改动**：
  - 商品数据（名称 / 卖点 / 参数 / 详情）→ 语义切块 → embedding（DashScope `text-embedding-v3`，**锁 1024 维**）→ 写索引；`KnnFloatVectorField` 的维度上限就是 1024，超了直接抛异常；
  - 字段：`docId` / `sourceType` / `sourceId` / `sku`（`StringField` 精确串，不参与分词）/ `title`、`content`（`CJKBigramFilter` 分词）/ `embedding`（HNSW，COSINE）/ `updatedAt`；
  - 检索：词项通道（BM25，Lucene 默认 `BM25Similarity`）与向量通道（`KnnFloatVectorQuery`，filter 带 `sourceType` / `sourceId`）各取 Top 20，**Java 侧 RRF（k=60）融合**后取 Top 8；
  - 增量：`content_hash` 未变则跳过，`updateDocument` 做单商品局部重建，下架走 `deleteDocuments`；
  - `manifest.json` 记 `{model, dim}`，启动校验不一致就拒绝启动并提示重建（HNSW 图不能改维度）。
- **明确不做**：自研 BM25、IK 分词（用 `CJKBigramFilter`）、cross-encoder 重排（Top 8 直接进 prompt）。
- **验收**：固定问题集命中正确商品；回答必须带来源商品 ID；商品下架后检索不到；**换个说法的同义问法也能召回**（这一条专门验证向量通道没被 BM25 压死）。
- **依赖**：AI-03（成本）、AI-08（文案/结构化基础）· **预估**：2–3 人日（含中文分词与 RRF 调参）

#### [ ] AI-12 只读工具调用
- **目标**：让模型查真实数据，同时守住权限边界。
- **改动**：工具白名单（查库存 / 查秒杀活动 / 查订单状态），全部只读；工具入参校验 + 调用方身份透传；禁止拼接 SQL；单次对话工具调用次数上限。
- **验收**：模型能正确调用工具并引用返回值；越权查询被拒；工具超时不拖垮整个回答。
- **依赖**：AI-11 · **预估**：3 人日

#### [ ] AI-13 评测集与回归脚本
- **目标**：把「感觉还行」变成「可对比的数字」。
- **改动**：20–30 条固定用例（输入 + 期望要点 + 评分方式）；脚本批量跑，输出准确率 / P95 延迟 / 单次成本；结果表进 README，作为能力基线。
- **验收**：一条命令跑完并生成报告；换模型 / 改 prompt 前后可对比。
- **依赖**：AI-08、AI-11 · **预估**：2 人日

#### [ ] AI-14 流式输出（SSE，仅 C 端，后置）

> **2026-12-13 调整**：管理端永远 JSON，不做流式；本任务只服务 C 端对话，排在 F 阶段。C 端第一版接口（AI-18）先走 JSON。
> **不依赖 AI-05**：流式的失败语义由本任务自己定义，不必等重试链做完。

- **目标**：C 端对话首字可感知，同时讲清「网关 + 虚拟线程 + 断流」的坑。
- **改动**：`/api/ai/chat/stream` SSE；网关关闭缓冲；前端打字机；断流后的错误提示。
- **流式比 JSON 多出来的四件事**（是工作量，不是阻碍）：
  1. **计量改成增量**：边转发边累加；厂商在末块回 `usage`（OpenAI 用 `stream_options.include_usage`）就直接用，不回就用累加值兜底 —— 不需要估。
  2. **调用记录两段写**：开流前插 `RUNNING`，正常结束改 `SUCCESS`；客户端断开改 `PARTIAL` 并记已发出的 token，这就是「半截回答算多少」的答案。
  3. **失败位置分成三种**：首 token 之前 → 仍能返 HTTP 错误并可 fallback；首 token 之后 → 只能 `event: error` + 客户端保留半截文本；进程被杀 → 没人写终态，靠 TTL 扫描把卡在 `RUNNING` 的记录收掉。
  4. **重试只在首 token 之前有意义**：吐过字再重试会让用户看到两段回答。
- **验收**：首字延迟 < 1s（真实模型）；中途断开落 `PARTIAL` 而不是 `SUCCESS`；进程被 kill 后 10 分钟内孤儿记录被收掉；网关不缓冲整包。
- **依赖**：AI-18 · **预估**：2 人日

---

### Phase 2B · C 端能力（2026-12-12 新增）

> 产品依据见 [AI产品功能规划](./AI产品功能规划.md) P2。C 端只加「问答」，不加任何交易动作。

#### [ ] AI-16 C 端会话与多轮上下文（阶段 A 首项）

- **目标**：登录用户能连续追问，会话可恢复、可回放、可控成本。
- **改动**：会话表（用户、商品 ID、轮数、状态、起止时间、摘要）+ 消息表（角色、内容脱敏、来源、token、耗时）；Redis 存热会话（TTL 30 分钟）；轮数上限 20；消息落库前脱敏。
- **配套**：管理端「AI 会话」回放（F2-12），只读，复用同两张表。
- **验收**：关闭页面再进能接着聊；第 3 轮能正确引用第 1 轮上下文；超 20 轮拒绝并给新会话入口；库中无明文手机号 / 地址。
- **依赖**：AI-01 · **预估**：1.5–2 人日

#### [ ] AI-17 C 端登录额度与频控（匿名后置）

> **2026-12-13 调整**：C 端必须登录，匿名入口本期不做；本节只保留登录用户的按天额度与频控，与 AI-04 同批，排在 F 阶段。

- **目标**：登录用户正常使用，成本不失控。
- **改动**：登录用户日额度（默认 20 次，按 `daily_quota` 配置）+ 简单频控；超限返回 `AI_QUOTA_EXCEEDED` 与恢复时间。
- **不做（后置）**：匿名额度、设备指纹、IP 计数、全局预算。
- **验收**：超限提示明确、不返回 500；跨实例计数一致；次日 0 点重置。
- **依赖**：AI-04 · **预估**：1 人日

#### [ ] AI-18 C 端接口与网关接入（第一版 JSON，登录必需）

- **目标**：C 端可调、权限清晰，管理端不受牵连。
- **改动（第一版）**：`/api/ai/chat` 走 JSON 同步返回；`/api/ai/bootstrap` 返回入口可用性、预置问题、剩余额度；网关要求登录态、CORS 放行、C 端与管理端限流分离；入口可用性由后端下发，前端不硬编码。
- **第二阶段（后置）**：加 `/api/ai/chat/stream` SSE（AI-14）与匿名准入。
- **验收**：未登录调用被拒并引导登录；不可用时 bootstrap 返回不可用、前端隐藏入口；管理端接口不受 C 端限流影响。
- **依赖**：AI-16 · **预估**：1.5 人日（JSON 版）


#### [ ] AI-21 上下文压缩与记忆（C 端核心）

- **目标**：20 轮后仍记得当前商品与用户说过的话，成本不随轮数线性增长。
- **改动（三段式，不做向量记忆）**：① 系统提示 + 商品锚点 `product_id`（永不压缩）；② 会话摘要（早期轮次 ≤ 200 字，增量更新，存会话表）；③ 最近 K 轮原文（默认 6，可配）。触发：消息数或估算 token 超预算时把最早一批轮次并入摘要；摘要超长则二次压缩。
- **规则**：压缩只影响发给模型的内容，不影响用户可见消息；摘要失败退化为滑窗；摘要生成走独立 scene（便于单独控成本）。
- **验收**：20 轮后能答「刚才那件商品的尺寸」；第 20 轮 token ≤ 第 1 轮 2 倍；摘要失败时对话不中断。
- **依赖**：AI-16 · **预估**：1.5–2 人日


#### [ ] AI-22 个人画像最小版

- **目标**：记住「用户自己说过 / 自己做过」的可解释数据，让回答有连续性。
- **改动**：三源——会话内显式偏好（模型抽取 + 用户可改）、已购/收藏聚合（跨服务只读）、会话摘要（AI-21 产物）；以「系统提示里的几行事实」注入，不做 embedding 检索。
- **红线**：不做行为推断（价格敏感度、家庭结构、消费能力）；手机号 / 地址等敏感字段不进画像；用户可查看、可清除、可关闭。
- **验收**：说过尺码后下一轮直接命中；清除后不再引用；关闭后按无画像回答。
- **依赖**：AI-21 · **预估**：1.5 人日（含已购聚合）/ 1 人日（仅显式偏好）

#### [ ] AI-19 双向内容安全
- **目标**：输入不被套、输出不越界。
- **改动**：输入侧注入 / 越狱 / 辱骂规则 + 长度与频率限制；输出侧敏感词、绝对化用语、医疗功效、价格承诺词典 + 改写；命中留痕（脱敏）；规则可配置、可关闭（默认开）。
- **验收**：20 条攻击用例 0 命中系统提示或他人数据；输出侧绝对化用语 0 出现；规则更新不需重启。
- **依赖**：AI-18 · **预估**：2.5 人日

#### [ ] AI-20 反馈与 badcase 闭环
- **目标**：把点踩变成可回归的用例。
- **改动**：`/api/ai/feedback`（👍/👎 + 原因）；badcase 表 + 管理端列表；一键转评测用例；同一问题 7 天内重复点踩超阈值告警。
- **验收**：点踩 5 分钟内管理端可见；转用例后下次回归覆盖；告警可关闭。
- **依赖**：AI-13、AI-18 · **预估**：1.5 人日

---

### Phase 3 · 可选

#### [ ] AI-15 商品查询 MCP Server
- 把只读工具包装成 MCP Server，供外部 AI 客户端接入。可选项，前两阶段没稳定前不做。**预估**：2 人日

---

## 五、排序理由与依赖

```
Phase 0 地基（已完成）：AI-00 → AI-01 → AI-02 → AI-07
                               ↘ AI-03

C 端主线（本期）：
  A 会话地基     AI-16
  B 工具调用     AI-12（只读白名单）
  C RAG         AI-11
  D 上下文压缩    AI-21
  E 个人画像      AI-22
  F 收尾         AI-19 → AI-17 → AI-14 → AI-20

后置/按需：AI-04（与 AI-17 同批）· AI-05 完整版（最小内核在 A 之前顺手做）· AI-06（4 个指标，随时可插）· AI-08 最小版（喂 RAG 语料）
```

- **先 A 后 B**：会话先立起来，否则上下文、回放、额度都没有挂载点；工具调用是「查真实数据」的最短路径，不需要 RAG 就能验证模型会不会正确选工具。
- **B 之后才 C**：先用工具拿到结构化事实（价格 / 库存 / 活动规则），再用检索补「这段描述说了什么」。两者混做时，分不清是工具选错还是召回错。
- **D 必须等 A 跑出真实长会话**：没有 20 轮真实数据，压缩阈值和摘要长度只能拍脑袋。
- **E 放在 D 之后**：画像需要「长期记忆载体」，而载体就是会话摘要；没有它，画像只能每轮重复塞 system prompt。
- **F 最后**：安全、额度、流式、反馈都是「对外放量前的门槛」。内部先跑通 A–E，才知道要拦什么、限多少、流式断在哪。
- **AI-04 后置**：C 端必须登录，三层额度的真实消费方是匿名场景；登录用户额度（AI-17）跟着 F 走就够。
- **AI-08 降级**：只保留最小版，作用是给 RAG 生产结构化语料，不再作为独立业务目标。

---

## 六、明确不做（不要顺手加）

- **匿名使用（本期）**：C 端必须登录；匿名体验与防刷等有真实开放需求再做。
- **管理端流式**：管理端一律 JSON 同步返回，流式只服务 C 端对话。
- **行为推断式画像**：价格敏感度、家庭结构、消费能力推断一律不做；画像只收「用户自己说过 / 自己做过」的数据。
- 图片 / 视频 / 语音生成：成本高、和电商后端闭环无关、展示不了工程深度。
- 自研模型、微调、私有化推理部署。
- 通用聊天机器人 / 通用 Agent 平台。
- **C 端交易动作**：代下单、代改地址、代领券、代退款 —— 涉及资金与账户安全，责任无法界定。
- **开放式闲聊 / 非本商城商品的通用问答**：无业务落点，幻觉与合规风险都不可控。
- 多智能体编排框架堆叠。
- **用模拟数据充当演示结果**：演示用真实 Key 录制，Mock 只服务于单元测试。
- Milvus / ES 集群级向量检索（单机够用，等有真实规模再说）。
- **把 AI 调用放进秒杀下单主链路**：AI 必须旁路、可失败、有兜底，任何情况下不能拖慢或阻断交易。

---

## 七、开源发布前检查

- [ ] 无任何明文密钥 / 密码 / 内网地址进仓库
- [ ] 无 Key 可启动，AI 功能给出明确「未配置」提示；README 首屏放录屏 + 「5 分钟配通」接入指引
- [ ] LICENSE 与英文摘要
- [ ] 演示 GIF 里包含一次**真实** AI 调用（用真实 Key 录制，注意遮挡 Key）
- [ ] README 贴评测表：准确率 / P95 / 单次成本

---

## 相关文档

- [AI服务说明](./AI服务说明.md) · [模块结构](./模块结构.md) · [多模型配置指南](./多模型配置指南.md)
- [数据库字段加密](../../框架组件/数据库字段加密.md) · [权限鉴权使用指南](../../框架组件/权限鉴权使用指南.md) · [指标埋点规范](../../规范/指标埋点规范.md)
