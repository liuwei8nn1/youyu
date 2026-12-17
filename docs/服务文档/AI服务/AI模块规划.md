# AI 模块规划（Roadmap）

> 本文件是 `youyu-ai` 的唯一推进清单。一项完成即把 `[ ]` 改成 `[x]`，并在对应服务文档补实现细节；**不做的事**写在文末，不要在迭代里顺手加。
> 定位：开源脚手架项目，非线上产品。验收标准围绕「别人能跑通、维护者能讲清楚」。
> **产品视角（做什么功能、给谁用、分几期）见 [AI产品功能规划](./AI产品功能规划.md)**；本文只回答「怎么实现」，任务编号 AI-xx 与产品功能 F* 的映射见该文第十六节。

**当前阶段**：Phase B（平台政策资料库与 RAG）—— Phase 0 的 AI-00 / AI-01 / AI-02 / AI-03 / AI-07 与 Phase A 的 AI-16 / AI-18 / AI-14 已完成（2026-12-13，后端；前端入口未接）。本期执行顺序为 **A 会话地基 → B 资料库 RAG → C 应用内只读工具 → D 压缩与润色**；MCP 与写操作（E）在工具稳定后做。
**最后更新**：2026-12-14

---

## 一、现状（2026-12-13 代码核对，2026-12-14 修订）

| 项 | 现状 | 影响 |
| --- | --- | --- |
| 调用方 | 无任何服务依赖 AI（`youyu-ai-api` / `youyu-ai-sdk` 模块保留作契约骨架，但内部 Feign 提供方已删，全仓库也没有调用方）；前端经网关 `/api/ai/**` 直调 | AI 是孤岛；润色改由 H5 直接调 `/api/ai/text/polish` |
| 调用记录 | `yy_ai_call_record` / `yy_ai_usage_stats` 已建表并有写入：`AiTextApplicationService` 每次调用落账（成功失败都记），`AiUsageStatsTask` 定时重算聚合 | 成本与效果可度量，是各阶段的验证依据 |
| Token 计量 | 取模型返回的真实 `Usage`（prompt / completion），`estimateTokens()` 已删除；成本按「分/千 token」整数微元计 | 成本账准，可做配额与报价 |
| 默认模型 | `ProviderCatalog` 只认 DB 中 `is_default=1` 的那一个；仅一个可用时它就是默认；多个启用却没设默认直接报配置错误 | 已消除「取 Map 第一个」的不确定性 |
| 配置机制 | `yy_ai_provider_config` / `yy_ai_model_config` / `yy_ai_scene_route` 落库，`ProviderCatalog` + `ModelCatalog` + `SceneRouteCatalog` 内存快照，变更走框架 CacheSync 广播（`ai` / `config`，Redis Stream 可靠投递）触发重建 | 启动不需要 key，改配置不重启 |
| 能力面 | 仅 polish / generate 两个同步文本接口，**无会话、无状态** | 这是本期的核心缺口：没有会话就没有压缩、工具、检索溯源的挂载点 |
| 订单内部契约 | `OrderFeignClient` 只有 `countUnfinishedByProduct`（商品删除前校验）；`InternalOrderController` 无登录上下文，靠网关不路由 `/internal/**` 隔离 | 「我的订单」需新增契约，归属靠显式传已认证 userId + 订单侧数据过滤 |
| 数据源 | 与主库同库 `youyu_db`（`application-dev.yml`）；`youyu_ai` 库已废弃 | 单库运维，AI 表可与业务表关联 |
| 密钥 | dev 仍是本地明文（个人项目、仅本机）；API Key 落库为密文 | 开源前需把 dev 密码改环境变量 |

---

## 二、判断基准

任何新增能力先过这三条，不过就不做：

1. **无 Key 不崩、不伪造**：访客 clone 后能启动，AI 功能明确提示「未配置」并给出配置路径，不返回假内容；真实效果靠 README 录屏与评测报告证明。
2. **咬住已有闭环**：只做商城商品 / 政策 / 本人订单相关的 AI，不做通用聊天，不碰交易链路。
3. **每层对应一个后端工程问题**：成本、并发、权限、归属、检索溯源、上下文成本，至少能讲清一个。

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

1. **`ProviderCatalog` 持有配置快照**：Caffeine 懒加载（首次访问回源 DB → 过滤不可用项 → 缓存 `Snapshot`），没有 `@PostConstruct`；广播或管理端写后调 `refresh()` 失效，下次访问重新回源；TTL 10 分钟只是兜底。客户端不在这里构建，由 `AiChatClientRegistry` 按 `provider_code + config_version` 缓存，版本没变就复用（避免每次刷新都新建连接池）。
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
| `scene_code` | `PRODUCT_QA` / `PRODUCT_DESC` / `SUMMARIZE` / `DEFAULT`（画像场景本期不建） |
| `provider_code` | 主提供商 |
| `fallback_code` | 降级提供商，可空 |
| `model_override` / `temperature` / `max_tokens` | 场景级参数覆盖 |
| `daily_quota` | 场景级日额度，空则继承全局（额度本期后置，字段保留） |

`yy_ai_call_record` — 调用明细（AI-03 已落地，**本期作为账本保留**）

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

聚合触发是 `interfaces/task/AiUsageStatsTask` 的 `@Scheduled`，每次重算「今天 + 昨天」，先删后插，天然幂等；不做增量累加，避免漏算/重算对不上。任务只做调度，核心逻辑在 `AiUsageStatsApplicationService#rebuildRecent()`；触发属「协议」层，所以放 `interfaces/task` 而不是 `/internal` 的服务间契约。默认启动 60s 后首跑、之后每 5 分钟（`youyu.ai.usage.rebuild-initial-delay-ms` / `rebuild-interval-ms`）。

> **本期新增的表在对应任务里描述**：会话 / 消息（AI-16）、政策资料 / 切块（AI-11）。原则不变：MySQL 是真源，索引 / 缓存可重建。

### 3.4 生效机制（已落地）

1. 管理端保存 → 写库（`api_key` 加密）→ `config_version + 1`。
2. 调 `CacheSyncPublisher.publishCacheClean("ai", "config", "ai:config")` 发一条缓存同步消息；框架的 CacheSync 消费者（Redis Stream + 消费者组 + ACK/重试）投递到本服务，`ProviderCatalog`、`ModelCatalog` 与 `SceneRouteCatalog` 各自实现 `CacheCleanHandler`，收到后失效自己的 Caffeine 快照（下次访问回源）；客户端由 `AiChatClientRegistry` 按版本惰性重建，未变的 provider 不重建。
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

### Phase 0 · 地基（已完成，本期不投入）

#### [x] AI-00 清理与基线
- **目标**：把现状里的事实性坑填平，给出可对比的起点。
- **改动**：`application-dev.yml` 密码改环境变量 + 本地覆盖；移除 `youyu.ai.providers` / `spring.ai.dashscope` 两套配置，官方 starter 用 `spring.ai.model.chat=none` 中和；`init-ai.sql` 只建结构不 seed；README 增加「无 Key 时的行为」。
- **验收**：`grep` 不到明文密码；不配 key 能启动且返回 `AI_NOT_CONFIGURED`；不再有两个 `ChatModel` Bean 竞争。
- **依赖**：无 · **预估**：0.5–1 人日
- **完成情况（2026-12-13）**：`AiClientConfig` / `AiProvidersConfig` 已删除；`youyu.ai.providers` 段移除；`init-ai.sql` 重写为 4 张表且不 seed；表空启动 + `AI_NOT_CONFIGURED` 已实测（`code=400001`，中文文案来自 `messages_zh_CN.properties`）。dev 数据库密码按决定保留明文（仅本机）。

#### [x] AI-01 提供商注册表与场景路由（懒加载）
- **目标**：消灭「取 Map 第一个」和「启动期就要 key」，模型选择可配置、可解释。
- **改动**：`ProviderCatalog`（内存快照 + 原子替换）；`SceneRoutePolicy`（纯规则）；`AiChatClientRegistry`（按 `config_version` 缓存 ChatClient）；默认 provider 取 DB `is_default`。
- **验收**：表空 → 启动成功、调用返回 `AI_NOT_CONFIGURED`；场景未命中 → DEFAULT；修改配置后旧实例不再被取用。
- **依赖**：AI-00 · **预估**：1.5–2 人日
- **完成情况（2026-12-13）**：`ProviderCatalog`（Caffeine 懒加载快照 + 广播失效）、`SceneRouteCatalog`、`SceneRoutePolicy`（场景 → DEFAULT → 默认提供商三级回落）、`SpringAiChatGateway` + `ChatClientFactory` / `OpenAiChatClientFactory`。刷新走框架 CacheSync 广播（`type=ai` / `subType=config`）。分层归位：业务代码从 `infrastructure/external/adapter` 迁到 `application/service`，`ProviderRegistry` / `SceneRouter` 收敛为 `domain/service` 的 `ProviderCatalog` / `SceneRouteCatalog` / `SceneRoutePolicy` + `external/adapter/chat`；入参校验走 `@CheckForm` + `Form`，文案键集中在 `youyu-ai-api` 的 `AiI18nKey`。一个偏离原描述的细节：**启动不预热**，首次调用才回源 DB。
  **2026-12-14 简化**：`ChatClientFactory` / `OpenAiChatClientFactory` / `SpringAiChatGateway` / `ChatGateway` / `ChatRequest` / `ChatResult` / `StreamChunk` 合并为 `AiChatClientRegistry`（建客户端 + 缓存 + ping 三件事一处做完）；中间几层只是在翻译 Spring AI 已有的类型。`AiI18nKey` 与润色 / 生成 DTO 定在 `youyu-ai-api`（同日一度迁到 impl 后回迁，api / sdk 模块保留作契约骨架）。

#### [x] AI-02 Mock ChatModel（仅测试作用域）
- **目标**：单测不花钱、不依赖网络、能注入故障；不进入生产装配。
- **验收**：`mvn test` 全程无网络无 Key；打出的 jar 中检索不到 `MockChatModel`。
- **依赖**：AI-01 · **预估**：1 人日
- **完成情况（2026-12-13）**：`src/test/java/com/youyu/ai/support/MockChatModel.java` 实现 `call` / `stream` 并记录最后一次 `Prompt`；单测 21 条全绿；`jar tf` 确认生产包中没有 `MockChatModel`。故障注入（超时 / 异常 / 限流）尚未做，等需要重试链时一起补。

#### [x] AI-03 真实用量与成本账
- **目标**：从「字符数估算」变成「真实 token + 可核对成本」；**本期作为账本继续保留**。
- **改动**：取 `ChatResponse.getMetadata().getUsage()`；落 `yy_ai_call_record`；`yy_ai_usage_stats` 定时先删后插聚合；成本整数微元。
- **验收**：单测成本零误差；真实调用后库里 token 与模型一致；按天查总量与金额一致。
- **依赖**：AI-01、AI-07 · **预估**：2 人日
- **完成情况（2026-12-13）**：表结构与代码全落地；单价「分/千 token」，`cost_micros = (prompt×输入单价 + completion×输出单价)×10`；实测 token / 成本与模型返回一致；打包版本兼容已通过（okio-jvm 抬到 3.16.4 解决 `NoSuchMethodError: Okio.socket`）。

#### [x] AI-07 管理端「AI 提供商配置」页面（2026-12-13 完成）
- **目标**：把 3.3 方案落地成可点的界面。
- **验收**：新增 provider 10 秒内生效；全表 `api_key` 密文；无权限 403；每次修改有操作日志；页面看不到明文 key。
- **依赖**：AI-01、AI-02 · **预估**：3–4 人日（前端占一半）
- **完成情况（2026-12-13）**：后端 `/ai/provider` 七端点 + `/ai/scene-route` 四端点，权限码 `ai:provider:*` / `ai:route:*`；写路径统一「落库 → CacheSync 广播 → 操作日志」；前端「平台运营 → AI 模型配置」（`platform/aiProvider/index.vue`），菜单 id 160–168 进 `init-auth.sql`；本地 + 假 OpenAI 端点全链路实跑通过。

---

### Phase A · 会话地基与用户端入口（AI-16 / AI-18）

> 对应产品 F-A1 / F-A2 / F-A3 / F-A4。会话只归属用户，`productId` 按消息携带；**用户端 SSE 流式、登录必需**（管理端仍 JSON 同步）。

#### [x] AI-16 会话与消息存储（含历史删除）　`2026-12-13 完成`
- **目标**：登录用户能新建会话、续聊、翻历史、删会话；消息可选携带 `productId`，商品上下文按消息生效。
- **改动**：
  - 会话表（`yy_ai_conversation`）：用户、状态、轮数、最后消息时间；消息表（`yy_ai_message`）：会话 ID、角色、内容、来源、`productId`、`token`、耗时、`request_id`。**会话与消息都带 `user_id`，且以登录态为准，接口不接收客户端传入的 `userId`**。
  - 能力：新建、续聊、历史列表（按更新时间倒序）、详情（完整消息流）、**删除会话（一并删消息、清理 Agent 检查点）**。
  - **正文口径**：聊天消息存**原文**（聊天记录是业务数据，不受「调用日志正文」开关影响）；只有调用账本的 `request_content` / `response_content` 受开关控制，默认不存。
  - **删除账本口径**：删会话时按会话内消息的 `request_id` 抹掉账本正文（`clear_content`），账本其余元数据（时间、用户标识、场景、模型、token、成本、耗时、状态、错误码、trace_id）保留供统计。
  - 会话不限制轮数（`turn_count` 仅做展示计数）；轮数用 SQL 原子自增（`turn_count = turn_count + 1`），并发下不丢更新。长会话上下文由模型级摘要压缩控制。
  - 会话标题：新建时用入参 `title`，没给则用默认文案（`ai.conversation.default.title`）；**「首条消息自动命名」后置**，首版列表里未命名的会话都显示默认标题。
- **验收**：关页再进能接着聊；A 用户拿 B 的会话 ID 查 / 删被拒；删除会话后消息不可查、账本正文被抹掉但统计仍在；默认配置（不记正文）下历史消息内容完整非空。
- **依赖**：AI-01 · **预估**：2 人日
- **明确不做（本期）**：管理端会话回放（F-X5）——复用同两张表，后置再做。

#### [x] AI-18 C 端接口与网关接入（SSE，登录必需）　`2026-12-13 完成`
- **目标**：用户侧可调、权限清晰，管理端不受牵连；商品页带上下文、首页普通问答。
- **改动**：
  - 接口（网关视角 `/api/ai/**`，`StripPrefix=2`，Controller 挂在 `/conversation`）：
    ```
    POST /api/ai/conversation/chat/stream       发送消息（SSE）：{ conversationId?, text, productId? }
                                                → event: meta / delta / sources / done / error
                                                （conversationId 为空 = 新会话，服务端随首条消息创建，
                                                meta 事件把真实 id 推回；没有独立的新建会话接口）
    GET  /api/ai/conversation/list              历史会话列表
    GET  /api/ai/conversation/detail?id=        会话详情（完整消息流）
    POST /api/ai/conversation/delete?id=        删除会话（含消息、Agent 检查点、账本正文）
    GET  /api/ai/conversation/bootstrap         入口可用性、预置问题、可选模型
    ```
  - **用户端发消息走 SSE**（F-A4 / AI-14，见下）；管理端接口一律 JSON 同步，不流式。
  - `productId` 来自消息入参（可选）：商品页入口带当前商品，首页入口不带；首版仅把商品 ID 写进系统提示，商品事实由阶段 C 的只读工具注入。
  - **上下文构成（已接入 ReactAgent + 摘要压缩）**：系统提示 + 可选商品锚点 + ReactAgent 检查点内的状态消息；状态消息累计估算 token 达模型阈值时由 `ConversationSummaryHook` 将早期对话压成摘要，保留首条提问与最近几轮；请求级 `context_messages` 作兜底窗口，首个提问与摘要始终保留。
  - SSE 帧的 `data` 由 Jackson 序列化（`JacksonJsonUtil`），不手拼 JSON；业务异常（会话无权 / 同会话忙）透传自身文案，技术异常统一 `ai.unavailable`。
  - **已知技术债（阶段 B 一并改）**：`MessageVO.sources` 与消息表的 `sources` 列目前是 JSON 文本，前端要自己 parse；阶段 B 引入真实来源时改为结构化 VO。
  - 网关要求登录态、C 端与管理端限流分离；入口可用性由后端下发，前端不硬编码。
- **验收**：未登录调用被拒并引导登录；不可用 bootstrap 返回不可用、前端隐藏入口；商品页消息带 `productId`、首页消息不带；SSE 逐片输出且带来源事件（阶段 A 为空列表）。
- **依赖**：AI-16 · **预估**：1.5 人日（会话 CRUD）+ 流式见 AI-14

#### [x] AI-14 用户端流式输出（SSE）　`2026-12-13 完成`
> **2026-12-13 调整**：从后置提前到阶段 A——用户端对话必须流式，否则首字等待体验极差；管理端仍 JSON 同步。**不依赖 AI-05 完整降级链**：失败语义由本任务自己定义。

- **目标**：用户端对话首字可感知，讲清「网关缓冲 + 虚拟线程 + 断流」三个坑。
- **改动**：`POST /api/ai/conversation/chat/stream` SSE（`produces=text/event-stream`）；请求线程取 `userId` 后交给虚拟线程（MDC 用 `ContextTaskDecorator` 透传）；前端打字机；来源事件随正文下发。
- **流式比 JSON 多出来的四件事**（是工作量，不是阻碍）：
  1. **计量改成增量**：边转发边累加；厂商在末块回 `usage`（OpenAI `stream_options.include_usage`）就直接用，不回则用片段累加兜底 —— 不需要估。
  2. **调用记录两段写**：开流前插 `RUNNING`，正常结束改 `SUCCESS`；**首 token 之后中断**改 `PARTIAL` 并保留半截回答；**首 token 之前失败**改 `FAIL`。客户端断开时服务端继续生成并落库（发送异常只吞，不影响账本与消息）。
  3. **失败位置分成三种**：首 token 之前 → 可切降级提供商（一次）；首 token 之后 → 只发 `event: error`，客户端保留半截文本；进程被杀 → 没人写终态，靠 `AiStreamReaperTask` 把卡在 `RUNNING` 的记录收掉。
  4. **重试只在首 token 之前有意义**：吐过字再重试会让用户看到两段回答。
  - **降级时账本要跟着改**：`settle` 同时回填实际使用的 `provider_code` / `model`，否则成本（按降级单价算）和提供商（记的是主提供商）互相矛盾。
  - **孤儿收尾**：默认阈值 35 分钟（= SSE 超时 30 分钟 + 5 分钟缓冲），每 5 分钟扫一次；阈值必须大于 SSE 超时，否则正常长回答会被误判。配置项 `youyu.ai.stream.orphan-timeout-ms` / `reap-interval-ms` / `reap-initial-delay-ms`。
- **验收**：真实模型下首字可感知地快于整段返回；已吐字后断流落 `PARTIAL` 且历史保留半截；未吐字失败落 `FAIL`；进程 kill 后孤儿记录被收掉；网关不缓冲整包。
- **测试**：`AiChatApplicationServiceTest` 覆盖归属拒绝、同会话互斥、事件序列、正文非空落库、账本两段写、断流 PARTIAL；`ReactAgentConversationAdapterTest` 覆盖多轮状态、摘要压缩与降级恢复。

---

### Phase B · 资料库管理与 RAG（AI-11）

> 对应产品 F-B1 / F-B2 / F-B3。知识库收敛为**管理端上传平台政策资料**（首版 PDF / DOCX / TXT），不再自动同步商品数据；商品事实走阶段 C 的只读工具。

#### [ ] AI-11 平台政策资料库与 RAG
> **选型定稿**：嵌入式 Lucene 10。不引 Milvus / ES / Qdrant，不新增容器。索引目录 `data/ai-index/knowledge/`（gitignore），MySQL `yy_ai_knowledge_chunk` 是真源，索引可重建。测试用 `ByteBuffersDirectory`（堆内存、不落盘），生产用 `MMapDirectory`，同一份代码只换 `Directory` 实现。

- **目标**：管理端上传政策资料→解析→切块→索引；用户提问召回原文并溯源，查不到就明说、不虚构。
- **改动**：
  - **资料表** `yy_ai_knowledge_doc`：`docId` / 文件名 / `fileId`（复用现有文件上传能力，`businessType=ai-policy`）/ 状态 / 切块数 / 上传时间 / 操作人。**处理状态**：`PENDING → PROCESSING → READY / FAILED`。
  - **切块表** `yy_ai_knowledge_chunk`：`docId` / `sourceId` / `title` / `content` / `embedding` / `content_hash` / `updatedAt`；embedding 用 DashScope `text-embedding-v3`，**锁 1024 维**（`KnnFloatVectorField` 上限就是 1024）；`manifest.json` 记 `{model, dim}`，启动校验不一致拒绝启动并提示重建。
  - **管理动作**：上传、列表（含处理状态）、查看处理状态、删除、**重新处理（FAILED 重跑）**。首版格式白名单 PDF / DOCX / TXT，扩展名与 MIME 走现有文件上传白名单；解析抽取文本 → 语义切块 → embedding → 写 MySQL → 建索引。
  - **检索**：词项通道（BM25，Lucene 默认 `BM25Similarity`）与向量通道（`KnnFloatVectorQuery`，COSINE，filter 限定 `sourceType` + **只取 READY 资料**）各取 Top 20，Java 侧 RRF（k=60）融合取 Top 8 进 prompt。中文分词用 `CJKBigramFilter`，不自研 BM25、不引 IK、不做 cross-encoder 重排。
  - **溯源**：事实性句子带来源标记（资料名 + 片段 + 更新时间）；价格 / 时间 / 库存 / 限制四类断言对不上片段就改写为「以页面 / 规则为准」。
  - **兜底**：检索为空或置信度低于阈值 → 「没查到这条信息」+ 出口；禁止用模型常识补全参数 / 政策 / 时效。
  - **删除**：删资料按 `docId` / `sourceId` 同步 `deleteDocuments` 清索引，不留孤儿片段；**未 READY 的资料不进检索结果**。
- **验收**：传 PDF 处理完状态 READY 且能检索到原文；损坏文件 FAILED 且不进检索；删资料后检索不到、重新处理后恢复；回答四类断言 100% 带来源；问资料里没有的规格得到「未提供该信息」且无虚构数值；换个说法的同义问法也能召回（验证向量通道没被 BM25 压死）。
- **依赖**：AI-03（成本）、现有文件上传能力 · **预估**：3 人日（含解析、中文分词与 RRF 调参）

---

### Phase C · 应用内只读工具（AI-12）

> 对应产品 F-C1 / F-C2。用 Spring AI 工具调用查结构化事实：当前商品 + **登录用户本人订单**。工具先应用内稳定，MCP 后置（AI-15）。

#### [ ] AI-12 只读工具调用 + 本人订单 SDK 契约
- **目标**：模型查真实数据、答案有据；订单严格按本人归属、字段最小化；越权被拒。
- **改动**：
  - **工具白名单**（查商品事实 / 查本人订单），全部只读；工具入参校验 + 调用方身份透传；禁止拼接 SQL；单次对话工具调用次数上限；可单独启停。
  - **商品事实工具**：按消息 `productId` 查名称 / 卖点 / 参数 / 规格 / 类目 / 库存状态 / 活动配置；商品上下文由消息携带的 `productId` 决定，模型不能自行换商品。
  - **本人订单工具 + 订单服务 SDK 契约**（本期新增，跨服务）：
    - 在 `OrderFeignClient` 新增契约，调用 `InternalOrderController` 的新端点（路径对齐现有 `/internal/orders` 短路径，**不加 `@Permission`**，服务间调用无登录上下文，隔离靠网关不路由 `/internal/**`）。
    - **入参**：`userId`（**由 AI 服务从登录态解析后显式透传，不接受消息体 / 查询参数里的 `userId`**）+ 分页 / 可选状态过滤。
    - **归属校验**：订单服务侧用该 `userId` 做数据过滤（`WHERE user_id = ?`），只返回本人订单；查不到 / 不属于本人的订单号明确回「查不到」并记审计。这是「在订单服务侧验证用户归属」的落点，不靠 AI 侧自称。
    - **响应字段白名单**：订单 ID、状态 / 状态文案、商品（ID / 名称 / 规格 / 数量）、金额（实付）、创建 / 支付时间。**明确不返回收货地址、电话、支付流水号**——DTO 层面就不定义这些字段，而不是「定义了不填」。
    - SDK 放 `youyu-order-sdk`，AI 通过 Feign 调用；AI 不直接依赖 `youyu-order-impl`。
  - 工具超时不拖垮整个回答：注明「部分信息未取到」并给详情页 / 订单页跳转。
- **验收**：模型正确选工具并引用返回值；查本人订单正确、查他人订单被拒并记审计；响应 JSON 中检索不到地址 / 电话 / 支付流水号；工具超时回答仍可用；越权调用 0 通过。
- **依赖**：AI-16（会话与身份）、订单 SDK 契约 · **预估**：3 人日（含跨服务契约与归属校验）

---

### Phase D · 上下文压缩与润色接入（AI-21 / AI-08）

#### [x] AI-21 上下文压缩（C 端核心，已落地摘要方案）
- **目标**：长会话仍记得当前商品与用户说过的话，成本不随轮数线性增长。
- **改动（已实施）**：① 系统提示 + 商品锚点 `productId`（永不压缩）；② 状态级摘要 `SystemMessage`（模型级阈值触发，保留首条提问 + 摘要 + 最近 K 条完整问答，写回 MySQL 检查点，不存会话表）；③ 请求级 `context_messages` 兜底窗口。
- **规则**：压缩只影响发给模型的内容，不影响用户可见消息；**摘要失败保持原历史不压缩，对话继续**；摘要调用复用会话所选模型（累加 usage 入账），不再单独设置 `SUMMARIZE` 场景路由。
- **验收**：长会话（20 轮以上）仍能回答「刚才那件商品的尺寸」；摘要失败时对话不中断。
- **依赖**：AI-16 · **状态**：已随 ReactAgent 接入实现（`ConversationSummaryHook` + `SummarizationHook`）

#### [ ] AI-08 商品描述润色接入（预览 / 应用 / 保存）
> **2026-12-13 调整**：从「文案生成闭环 / RAG 语料生产」改为「把润色接进商品编辑页」。政策资料库（AI-11）不再依赖商品文案语料。
> **2026-12-14 调整**：不再经商品服务转发，直接 H5 → 网关 → `POST /api/ai/text/polish`。

- **目标**：运营在商品编辑页触发润色，结果先预览、再应用、最后保存；AI 产出不自动落库。
- **改动**：前端直调 `/api/ai/text/polish`（无需新 AI 能力，也不需要商品服务加接口）；商品编辑页加「AI 润色」按钮 → 预览抽屉（可编辑 / 重生成）→「应用」写回表单 →「保存」才落库；失败保留原文并给可重试提示。
- **验收**：全链路可走通；未点保存前商品描述不变；失败时原文不被覆盖。
- **依赖**：AI-07（现有 polish 能力已在线） · **预估**：1 人日（主要是前端）

---

### Phase E · 后置扩展（工具稳定后）

#### [ ] AI-15 只读 MCP Server（后置扩展）
- **定位**：把应用内已稳定的只读能力（商品事实 / 本人订单）**以 MCP 形式对外暴露**，是工具能力的扩展出口，不是本期交付。前置是 AI-12 工具契约与权限边界稳定；MCP 端沿用同样的归属约束与字段最小化。

#### [ ] AI-23 写操作确认链（地址等，后续阶段）
- **定位**：新增收货地址等写操作，交互链路固定为 **AI 生成待执行内容 → 用户检查并明确确认 → 后端执行**，三步缺一不可，AI 不得自行提交。涉及资金 / 账户的动作另行评估，本期一律不做。
- **验收**：未经明确确认后端不执行任何写操作；确认卡片展示待写入内容；执行结果可追溯。

---

### 后置与按需（本期不占 A–D 时间）

| 任务 | 内容 | 依赖 / 触发 |
| --- | --- | --- |
| AI-04 / AI-17 | 配额与限流、C 端登录额度与频控（默认 20 次 / 日） | 对外放量或要控成本时；与匿名准入同批 |
| AI-05 | 超时 / 重试 / 降级链完整版（Sentinel 熔断 + 多级 fallback） | A–D 只保留「连接 / 读超时 + 一次 fallback + 明确错误码」最小内核，缺了请求会挂死 |
| AI-06 | 指标与可观测（压缩版 4 个指标：`ai_call_total` / `ai_latency_seconds` / `ai_tokens_total` / `ai_cost_micros_total`） | 随时可插；不做 Grafana 面板 |
| AI-13 | 评测集与回归脚本（含「无依据不虚构」「越权 / 泄露」用例） | 需要真实 Key，走环境变量注入 |
| AI-19 | 双向内容安全完整版 | A–D 先做基础防线（注入拦截 + 输出不承诺 + 不虚构）。规则可配置、可关闭 |
| AI-20 | 反馈与 badcase 闭环 | 上线有真实流量后 |
| AI-22 | 个人画像（**本期移除**） | 会话摘要已覆盖「记得住」；画像的隐私与跨服务成本本期不值。恢复时再做行为无关的最小版 |

---

## 五、排序理由与依赖

```
Phase 0 地基（已完成）：AI-00 → AI-01 → AI-02 → AI-07
                               ↘ AI-03（账本，本期继续保留）

本期主线：
  A 会话地基  AI-16 → AI-18 → AI-14（SSE，用户端流式）　✅ 2026-12-13 后端完成，前端未接
  B 资料库RAG AI-11（依赖 AI-03 账本 + 现有文件上传）
  C 只读工具  AI-12（依赖 AI-16 身份/会话 + 订单 SDK 契约）
  D 压缩润色  AI-21（依赖 AI-16 真实长会话）、AI-08（依赖现有 polish）

后置/扩展：E AI-15（依赖 AI-12 稳定）、AI-23；以及 AI-04/05/06/13/17/19/20（按需）
本期移除：AI-22 画像、跨商品比较
```

- **A 最先**：会话先立起来，否则上下文压缩、溯源、工具都没有挂载点；身份归属也在这里定死（接口不接客户端 `userId`）。
- **A → B → C**：先把「有据可依、查不到不虚构」做实（B 政策资料库），再接结构化事实工具（C 商品 / 本人订单）。两者职责分开：政策规则走检索，结构化事实走工具；混做时分不清是召回错还是工具选错。
- **C 才接订单**：本人订单必须先有会话里的已认证用户身份，且订单 SDK 契约在订单服务侧做归属过滤，不能靠 AI 自称。
- **D 在 A 之后**：压缩阈值 / 摘要长度要依据真实长会话调，没有会话数据只能拍脑袋；润色接入复用现有 polish，独立可插。
- **E 最后**：MCP 是工具稳定后的扩展出口；写操作（地址等）需要独立的确认链设计，都排在 A–D 之后。
- **只保留最小内核**：A–D 期间降级只做「连接 / 读超时 + 一次 fallback + 明确错误码」，完整熔断链推到后置；流式不后置——用户端在 A 阶段就用 SSE，失败语义由 AI-14 自己定义。
- **账本不关**：AI-03 的成本调用记录在所有阶段保留，是验证与成本核算的唯一数据源。

---

## 六、明确不做（不要顺手加）

- **匿名使用（本期）**：C 端必须登录；匿名体验与防刷等有真实开放需求再做。
- **管理端流式**：管理端一律 JSON 同步返回（数据量小，无需流式）；流式只服务用户端，且在阶段 A 就做。
- **用户画像 / 行为推断（本期移除，AI-22）**：价格敏感度、家庭结构、消费能力推断一律不做；会话摘要已覆盖记忆需求。
- **跨商品比较（本期移除）**：会引入多商品上下文归因与推荐边界问题；消息只携带一个可选 `productId`。
- **C 端交易动作**：代下单、代改地址、代领券、代退款 —— 涉及资金与账户安全；写操作后置阶段也必须走确认链。
- **通用聊天 / 非本商城商品问答**：无业务落点，幻觉与合规风险都不可控。
- 图片 / 视频 / 语音生成；自研模型、微调、私有化推理部署；多智能体编排框架堆叠。
- **用模拟数据充当演示结果**：演示用真实 Key 录制，Mock 只服务于单元测试。
- Milvus / ES 集群级向量检索（单机 Lucene 够用，等有真实规模再说）。
- **把 AI 调用放进秒杀下单主链路**：AI 必须旁路、可失败、有兜底，任何情况下不能拖慢或阻断交易。

---

## 七、开源发布前检查

- [ ] 无任何明文密钥 / 密码 / 内网地址进仓库
- [ ] 无 Key 可启动，AI 功能给出明确「未配置」提示；README 首屏放录屏 + 「5 分钟配通」接入指引
- [ ] LICENSE 与英文摘要
- [ ] 演示 GIF 里包含一次**真实** AI 调用（用真实 Key 录制，注意遮挡 Key）
- [ ] README 贴评测表：准确率 / P95 / 单次成本 / 无依据虚构率 / 越权泄露率

---

## 相关文档

- [AI产品功能规划](./AI产品功能规划.md) · [AI服务说明](./AI服务说明.md) · [模块结构](./模块结构.md) · [多模型配置指南](./多模型配置指南.md)
- [文件上传](../../框架组件/文件上传.md)（资料上传复用的现有能力） · [权限鉴权使用指南](../../框架组件/权限鉴权使用指南.md) · [指标埋点规范](../../规范/指标埋点规范.md)
