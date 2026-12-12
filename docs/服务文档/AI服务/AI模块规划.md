# AI 模块规划（Roadmap）

> 本文件是 `youyu-ai` 的唯一推进清单。一项完成即把 `[ ]` 改成 `[x]`，并在对应服务文档补实现细节；**不做的事**写在文末，不要在迭代里顺手加。
> 定位：开源 + 面试作品，不是线上产品。验收标准围绕「别人能跑通、我能讲清楚」。
> **产品视角（做什么功能、给谁用、分几期）见 [AI产品功能规划](./AI产品功能规划.md)**；本文只回答「怎么实现」，任务编号 AI-xx 与产品功能 Fx-x 的映射见该文第十二节。

**当前阶段**：Phase 0（地基）未开始
**最后更新**：2026-12-11

---

## 一、现状（2026-12-11 代码核对，非文档描述）

| 项 | 现状 | 影响 |
| --- | --- | --- |
| 调用方 | 除 `youyu-ai` 自身外，全仓库无一处依赖 `youyu-ai-sdk`、无一处调用 `AiFeignClient` | AI 是孤岛，商品服务的「AI 集成示例」只是文档设想 |
| 调用记录 | `yy_ai_call_record` / `yy_ai_usage_stats` 已建表，但无 entity / mapper / 写入代码 | 没有账本，成本与效果都无法度量 |
| Token 计量 | `estimateTokens()` 按字符数估算 | 成本账不准，无法做配额和报价 |
| 默认模型 | `getDefaultChatClient()` 取 `Map` 第一个 value | HashMap 顺序不稳定，实际用哪个模型不可控 |
| 配置机制 | `youyu.ai.providers` 自建 + `spring.ai.dashscope` 官方两套并行 | 两套都可能生效，排查困难 |
| 能力面 | 仅 polish / generate 两个同步文本接口 | 无流式、无工具调用、无检索、无结构化输出 |
| 数据源 | 独立库 `youyu_ai`（`application-dev.yml`） | 与主库分离，跨库查询不可用，运维多一套 |
| 密钥 | `application-dev.yml` 中数据库密码明文硬编码 | 开源前必须处理 |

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

### 3.2.2 启动期依赖（改造的关键，否则 DB 方案落不了地）

现状是**启动期就把 Client 建好了**：`AiClientConfig#chatClients()` 是 `@Bean`，从 `youyu.ai.providers` 读配置装配 `Map<String, ChatClient>`；同时 `spring-ai-alibaba-starter-dashscope` 的自动配置也会建一个 `DashScopeChatModel` Bean。两条路都要求「启动时就有 key」，与「key 在 DB」直接冲突。

改造要求：

1. **删掉启动期 `@Bean Map<String, ChatClient>`**，改为 `ProviderRegistry` 懒加载：首次用到某个 `provider_code` 时 `SELECT` → 解密 → 建 `ChatModel` → 按 `config_version` 缓存到 `ConcurrentHashMap`。
2. **中和官方 starter 的自动配置**：`spring.ai.model.chat=none`（或 exclude 对应 AutoConfiguration），避免它在启动时索要 key、也避免和自建注册表抢同一个 `ChatModel` Bean。
3. **表空可启动，但不伪造**：`init-ai.sql` 只建结构，**不 seed 任何可用 provider**；表空时服务正常启动，AI 接口返回 `AI_NOT_CONFIGURED`，管理端展示「去配置」引导。测试用 Mock 放在 test 源码里，生产包不装配。
4. **代价与补偿**：首个请求多几毫秒（可接受）；管理端「测试连通性」天然完成预热；DB 不可用时 AI 不可用，但 AI 服务本来就依赖 DB 记账，不算新增故障点。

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

### 3.4 生效机制

1. 管理端保存 → 写库（`api_key` 加密）→ `config_version + 1`。
2. 发布一条 Redis 消息，各实例收到后重建对应 `ChatModel` / `ChatClient`，`ConcurrentHashMap` 原子替换。
3. SDK 侧 Caffeine 缓存 key 加入 `provider_code + model + config_version`，配置变更天然不命中旧缓存；**失败结果不缓存**。
4. 目标：配置变更 **10 秒内生效，不重启**。

### 3.5 安全红线

- 密钥只加密落库，任何读接口不得回显明文；列表只给掩码 + `hasApiKey` 布尔。
- 主密钥 `youyu.crypto.master-key` 只能经环境变量注入，**禁止与密文同库、禁止提交仓库**。
- 配置读写接口必须挂 `@Permission`（权限码如 `ai:provider:update`），写操作走操作日志。
- 密钥禁止出现在日志、异常堆栈、测试桩响应、前端 sourcemap 中；异常信息统一脱敏。
- 连通性测试只发 `max_tokens=1` 的最小请求，避免被当成免费额度刷。

### 3.6 接口草案

```
GET    /admin/ai/providers                列表（掩码）
POST   /admin/ai/providers                新增
PUT    /admin/ai/providers/{code}         修改（key 传空表示不改）
POST   /admin/ai/providers/{code}/test    连通性测试
PUT    /admin/ai/providers/{code}/default 设为默认
PUT    /admin/ai/providers/{code}/status  启停
GET    /admin/ai/routes                   场景路由
PUT    /admin/ai/routes/{scene}           修改路由与额度
GET    /admin/ai/usage?from=&to=          用量与成本汇总
```

---

## 四、任务清单

### Phase 0 · 地基（先做，做完再谈业务）

#### [ ] AI-00 清理与基线
- **目标**：把现状里的事实性坑填平，给出可对比的起点。
- **改动**：
  - `application-dev.yml` 数据库密码改为环境变量 + 本地覆盖文件（开源前必做）。
  - 移除 `youyu.ai.providers` 与 `spring.ai.dashscope` 两套配置：官方 starter 用 `spring.ai.model.chat=none` 中和掉自动配置，自建配置类整体删除（后续由 DB 取代）。
  - `init-ai.sql` 只建表结构，**不 seed 可用 provider**（避免把假数据当默认）。
  - README 增加「AI 模块在没有 Key 时的行为」一节：能启动、功能不可用、去哪配。
- **验收**：`grep` 不到明文密码；不配任何 key 能启动，AI 接口返回 `AI_NOT_CONFIGURED` 而非伪造内容；不再有两个 `ChatModel` Bean 竞争。
- **依赖**：无 · **预估**：0.5–1 人日

#### [ ] AI-01 提供商注册表与场景路由（懒加载）
- **目标**：消灭「取 Map 第一个」和「启动期就要 key」，模型选择可配置、可解释。
- **改动**：`ProviderRegistry`（`provider_code → ChatClient`，按 `config_version` 懒加载 + 原子替换）；`SceneRouter`（`scene → provider + 参数覆盖`）；默认 provider 取 DB 中 `is_default` —— 仅一个启用时它即默认，多个启用但未设默认则报配置错误，零个启用则返回 `AI_NOT_CONFIGURED`。
- **验收**：单测覆盖「表空 → 启动成功、调用返回 `AI_NOT_CONFIGURED`」「场景未命中 → 走 DEFAULT」「路由指向不存在 code → 明确异常」「修改配置后旧实例不再被取用」。
- **依赖**：AI-00 · **预估**：1.5–2 人日

#### [ ] AI-02 Mock ChatModel（仅测试作用域）
- **目标**：单测不花钱、不依赖网络、能注入故障；**不进入生产装配，不作为产品默认行为**。
- **改动**：
  - `MockChatModel` 实现 Spring AI `ChatModel`，确定性输出 + 固定 `usage`；放在 `src/test`（或 `@Profile("test")` 且从生产包排除）。
  - 支持故障注入：正常 / 超时 / 抛异常 / 限流，用于验证重试、降级顺序与熔断。
  - 生产配置不提供 mock 选项，界面无「模拟模式」开关；未配置即不可用。
- **验收**：`mvn test` 全程无网络、无 Key；单测能断言重试次数、降级顺序、熔断打开；打出的 jar 中检索不到 `MockChatModel`。
- **依赖**：AI-01 · **预估**：1 人日

#### [ ] AI-03 真实用量与成本账
- **目标**：从「字符数估算」变成「模型返回的真实 token + 可核对成本」。
- **改动**：
  - 用 `ChatResponse.getMetadata().getUsage()` 取 prompt / completion / total tokens，删除 `estimateTokens()`。
  - 落 `yy_ai_call_record`：补 `request_id`、`provider_code`、`scene_code`、`model`、`prompt_tokens`、`completion_tokens`、`cost_micros`、`status`、`error_code`、`trace_id`；**请求/响应正文脱敏后截断存储，可配置关闭**。
  - `yy_ai_usage_stats` 按 `user × scene × date` 聚合，用定时任务或事件异步写，不阻塞主调用。
  - 成本 = `prompt_tokens × 输入单价 + completion_tokens × 输出单价`，整数分存储。
- **验收**：单测断言成本计算零误差；一次真实调用后库里有一条记录且 token 与模型返回一致；管理端能按天查总量与金额。
- **依赖**：AI-01、AI-07（单价字段）· **预估**：2 人日

#### [ ] AI-04 配额与限流
- **目标**：成本可控，滥用可挡。
- **改动**：Redis 日额度（用户级 / 场景级 / 全局级三层，取最严）；超限返回明确错误码而非 500；额度变更即时生效；与框架现有 Redis 限流组件复用，不另造轮子。
- **验收**：并发打满额度时只有允许的请求通过；跨实例计数一致；次日自动重置。
- **依赖**：AI-03 · **预估**：1–1.5 人日

#### [ ] AI-05 超时、重试与降级链
- **目标**：模型抖动不能变成业务 500。
- **改动**：超时（连接/读取分开）→ 重试（仅对幂等的 5xx/超时，最多 N 次）→ 切 fallback → 仍失败则返回明确错误码 `AI_UNAVAILABLE`，由界面提示重试，**不返回伪造内容**；熔断复用 Sentinel（已在依赖内）。
- **验收**：故障注入下能按预期顺序降级并留痕；熔断打开后不再打真实模型；降级次数有指标。
- **依赖**：AI-02、AI-05 前置的 AI-01 · **预估**：1.5 人日

#### [ ] AI-06 指标与可观测
- **目标**：面试能拿出「AI 调用大盘」。
- **改动**：Micrometer 指标 `ai_call_total{provider,scene,status}`、`ai_latency_seconds`、`ai_tokens_total{type}`、`ai_cost_micros_total`、`ai_fallback_total{reason}`；日志带 `trace_id` + `config_version`。
- **验收**：`/actuator/prometheus` 能看到上述指标；Grafana 加一个 AI 面板（QPS / P95 / 失败率 / 每日成本）。
- **依赖**：AI-03 · **预估**：1 人日

#### [ ] AI-07 管理端「AI 提供商配置」页面
- **目标**：把 3.3 的方案落地成可点的界面。
- **改动**：按 3.6 接口实现后端（密钥 `@EncryptedField`、掩码回显、`@Permission`、操作日志）；前端 `youyu-admin` 新增菜单与页面（列表 / 编辑 / 测试连通 / 切默认 / 启停）；场景路由与额度同页。
- **验收**：新增一个 provider 后 10 秒内生效、无需重启；全表 `api_key` 列均为密文；无权限用户 403；每次修改有操作日志；页面上永远看不到明文 key。
- **依赖**：AI-01、AI-02 · **预估**：3–4 人日（前端占一半）

---

### Phase 1 · 业务闭环

#### [ ] AI-08 商品文案生成闭环
- **目标**：从「一个接口」变成「运营真能用的一条流程」。
- **改动**：生成 → 编辑 → 保存到商品 → 保留历史版本可回滚；Prompt 模板外置（Nacos 或 DB，带版本号）；要求模型输出 JSON 并按 schema 校验，校验失败重试一次后转人工。
- **验收**：管理端完成一次「生成 → 改两个字 → 保存 → 回滚」全流程；模板改版不影响历史记录。
- **依赖**：Phase 0 · **预估**：2–3 人日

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

### Phase 2 · 差异化（面试主战场）

#### [ ] AI-11 商品知识库 RAG
- **目标**：能回答「这个商品和竞品差在哪」这类需要检索的问题。
- **改动**：商品数据 → 分块 → 向量化 → 存储（**先单机 / MySQL，不上 Milvus**）；增量更新与删除；检索结果带 `product_id` 与字段来源。
- **验收**：固定问题集命中正确商品；回答必须带来源商品 ID；商品下架后检索不到。
- **依赖**：AI-03（成本）、AI-08（文案/结构化基础）· **预估**：3–4 人日

#### [ ] AI-12 只读工具调用
- **目标**：让模型查真实数据，同时守住权限边界。
- **改动**：工具白名单（查库存 / 查秒杀活动 / 查订单状态），全部只读；工具入参校验 + 调用方身份透传；禁止拼接 SQL；单次对话工具调用次数上限。
- **验收**：模型能正确调用工具并引用返回值；越权查询被拒；工具超时不拖垮整个回答。
- **依赖**：AI-11 · **预估**：3 人日

#### [ ] AI-13 评测集与回归脚本
- **目标**：把「感觉还行」变成「可对比的数字」。
- **改动**：20–30 条固定用例（输入 + 期望要点 + 评分方式）；脚本批量跑，输出准确率 / P95 延迟 / 单次成本；结果表进 README，可直接写进简历。
- **验收**：一条命令跑完并生成报告；换模型 / 改 prompt 前后可对比。
- **依赖**：AI-08、AI-11 · **预估**：2 人日

#### [ ] AI-14 流式输出（SSE）
- **目标**：体验层面补一块，同时能讲清「网关 + 虚拟线程 + 超时」的坑。
- **改动**：`/ai/stream` SSE 接口；网关超时与缓冲配置；前端打字机效果；断流后的错误提示。
- **验收**：首字延迟 < 1s（真实模型）；中途断开不产生脏记录；网关不缓冲整包。
- **依赖**：AI-05 · **预估**：2 人日

---

### Phase 3 · 可选

#### [ ] AI-15 商品查询 MCP Server
- 把只读工具包装成 MCP Server，供外部 AI 客户端接入。加分项，前两阶段没稳定前不做。**预估**：2 人日

---

## 五、排序理由与依赖

```
AI-00 → AI-01 → AI-02 → AI-07
                    ↘ AI-03 → AI-04 → AI-06
                    ↘ AI-05 → AI-14
AI-07 + AI-03 → AI-08 → AI-09
AI-08 → AI-11 → AI-12
AI-08/11 → AI-13
```

- **先做 07 再做 08**：没有配置页，每次换 key 都要改文件重启，Phase 1 会被反复打断。
- **先做 03 再做 04**：没有真实 token，配额只能按次数算，价格模型讲不圆。
- **11 不提前**：RAG 的效果高度依赖 08 沉淀的结构化商品数据和 09 的内容规范，早了就是一堆脏向量。

---

## 六、明确不做（不要顺手加）

- 图片 / 视频 / 语音生成：成本高、和电商后端闭环无关、展示不了工程深度。
- 自研模型、微调、私有化推理部署。
- 通用聊天机器人 / 通用 Agent 平台。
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
