# AI 服务说明

> 📖 **推荐阅读顺序**：本文件（功能概览） → [模块结构](./模块结构.md)（代码组织） → [启动指南](./启动指南.md)（运行项目） → [多模型配置指南](./多模型配置指南.md)（多厂商配置） → [快速参考](./快速参考.md)（API 速查）

## 一、服务概述

> **本期路线（2026-12-13 重排）**：服务已同时具备「无状态单轮」能力（润色 / 生成）与「有状态多轮」能力（用户端会话 + SSE 流式，阶段 A 已落地）。后续按 [AI 模块规划](./AI模块规划.md) 推进：政策资料库 RAG → 应用内只读工具 → 上下文压缩 → MCP 与写操作。

YouYu AI Service 是一个独立的 AI 能力微服务，提供文本润色、文本生成等 AI 功能。基于 Spring AI 框架实现，支持多种 AI 提供商（阿里云通义千问、OpenAI、硅基流动等）。

选择独立微服务而非嵌入式的原因：
- 职责清晰，便于统一管理
- 可以集中处理限流、缓存、监控
- 避免每个服务都配置 AI Provider
- 便于后续扩展更多 AI 功能

## 二、模块结构

```
youyu-ai/
├── youyu-ai-api/          # 预留契约骨架（AiI18nKey、润色 / 生成文本 DTO）
├── youyu-ai-impl/         # 业务实现（DDD 四层，含对外 REST 接口）
├── youyu-ai-sdk/          # 预留 SDK 骨架（当前无服务调用）
└── youyu-ai-bootstrap/    # 启动模块（配置 + 入口）
```

**当前不提供内部 Feign 提供方**：AI 能力由前端经网关直接调用（`/api/ai/**` + LOGIN），
`youyu-ai-api` / `youyu-ai-sdk` 仅保留作预留骨架（`InternalAiController` 已删，无服务依赖）。

详细目录树与分层说明见 [模块结构.md](./模块结构.md)。

## 三、技术栈

- **Spring Boot 4.1.3**
- **Spring AI 2.0.3**（统一 OpenAI 兼容协议；通义千问走 DashScope compatible-mode）
- **Spring AI Alibaba agent-framework 2.0.3.0**（会话用 `ReactAgent` 执行，传递引入 graph-core；不引 starter / dashscope，不引入第二套 ChatModel）
- **Spring Cloud 2025.1.5 · Spring Cloud Alibaba 2025.1.0.0**
- **Java 25**
- **MyBatis Plus 3.5.18.1**
- **Nacos**（配置中心 + 注册中心）

> 版本矩阵与选型理由见 [技术选型.md](./技术选型.md)。

## 四、支持的 AI 提供商

1. **阿里云通义千问** - 主力推荐（是否默认以库里 `is_default=1` 为准）
   - 模型：qwen-turbo, qwen-plus, qwen-max
   - 接入方式：`base-url: https://dashscope.aliyuncs.com/compatible-mode/v1`（OpenAI 兼容端点，不依赖 DashScope 专有 SDK）
   - 优势：中文处理能力强，成本低
2. **OpenAI**
   - 模型：gpt-3.5-turbo, gpt-4
   - 优势：国际通用，生态完善
3. **硅基流动（SiliconFlow）** 等 OpenAI 兼容接口

选型建议：中文场景推荐通义千问（成本低、中文处理好）；国际场景推荐 OpenAI；也可按场景混合使用。所有提供商都通过同一个 OpenAI SDK 访问，新增厂商只需在 `yy_ai_provider_config` 里加一行（`base_url` + `model` + `api_key`）。多提供商配置详见 [多模型配置指南.md](./多模型配置指南.md)。

## 五、核心功能

按「有没有会话」分成两条独立用例线，不要混着写：

| 用例线 | 场景 | 入口 | 有没有历史/上下文 | 是否需要工具 |
| --- | --- | --- | --- | --- |
| 一次性文本 | 润色、生成 | `/text/polish`、`/text/generate` | 没有，一次一问一答 | 不需要 |
| 会话 | C 端流式问答 | `/conversation/chat/stream` | 有，同一会话复用 Agent 状态（请求级窗口默认最近 10 条历史） | 未来加（ReactAgent tools）；现在没有 |

一次性文本是 `ChatClient.prompt().user(...).call()`，纯函数式；会话交给 Spring AI Alibaba 的 `ReactAgent`
（`ReactAgentConversationAdapter` 装配，应用层只依赖 `ConversationAgent` 端口），上下文与执行现场在 Agent 状态（saver 检查点）里，
系统提示、商品锚点与窗口裁剪在请求级拦截器完成。
两条线都只走 `AiChatClientRegistry` 拿 ChatClient（同一家厂商同一配置版本复用同一个客户端）。

### 1. 文本润色 `POST /ai/text/polish`

- 支持多种风格（professional / casual / marketing / concise）
- 支持多语言、长度限制

**请求：**
```http
POST /api/ai/text/polish
Content-Type: application/json

{
  "originalText": "这个产品很好用",
  "style": "marketing",
  "targetLanguage": "zh",
  "maxLength": 100
}
```

**响应：**
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "polishedText": "这款产品以其卓越的性能和人性化的设计，为用户带来前所未有的使用体验...",
    "modelName": "qwen-plus",
    "tokensUsed": 85,
    "processingTimeMs": 1250
  }
}
```

### 2. 文本生成 `POST /ai/text/generate`

- 支持自定义提示词、主题指定
- 支持长度（short/medium/long）和创造性程度控制

**请求：**
```http
POST /api/ai/text/generate
Content-Type: application/json

{
  "prompt": "请为一款智能手表写一段产品介绍",
  "topic": "智能穿戴设备",
  "length": "medium",
  "temperature": 0.7
}
```

**响应：**
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "generatedText": "全新智能手表，融合科技与时尚...",
    "modelName": "qwen-plus",
    "tokensUsed": 120,
    "processingTimeMs": 1800
  }
}
```

**入参校验**（`@CheckForm` + `Form.validate()`，失败抛 `ClientFaultException` → **HTTP 400**，文案走 `AiI18nKey`，中英两份）：

| 字段 | 规则 |
| --- | --- |
| `prompt` | 必填，≤ 4000 字 |
| `topic` | 可选，≤ 200 字符（主题会拼进提示词，不设限等于绕过 prompt 上限） |
| `length` | 可选，`short` / `medium` / `long` |
| `temperature` | 可选，0–1 |
| `maxTokens` | 可选，1–8192 |
| 润色侧 `originalText` | 必填，≤ 4000 字 |
| 润色侧 `style` | 可选，`professional` / `casual` / `marketing` / `concise` |
| 润色侧 `targetLanguage` | 可选，≤ 32 字符 |
| 润色侧 `maxLength` | 可选，1–20000 |

> 上面两个路径经网关 `/api/ai/**`（LOGIN，`StripPrefix=2`），Controller 挂在 `/text` 上；这里写的是**前端视角**的完整路径。
> 一次性文本**不建会话、不带历史**：一次请求一个提示词，除业务参数外不拼任何上下文，也就不需要 agent。
> 写入权限不由 AI 服务把关：润色结果只是文本，写回商品由商品保存接口自己鉴权（所以这两个端点不挂 `@Permission`）。

### 3. 配置管理（管理端）

网关 `/api/ai/**` → `ai-service`（`StripPrefix=2`），前端页面「平台运营 → AI 模型配置」（`youyu-admin/src/views/platform/aiProvider/index.vue`）。
下表是网关视角路径，Controller 实际映射为 `/provider/**` / `/scene-route/**`。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| GET | `/ai/provider/list` | `ai:provider:view` | 列表（只回 `maskedApiKey` + `hasApiKey`） |
| GET | `/ai/provider/detail?id=` | `ai:provider:view` | 详情 |
| POST | `/ai/provider/create` | `ai:provider:create` | 新增：编码唯一（`^[a-z0-9_-]{1,64}$`），明文密钥必填，落库前加密 |
| POST | `/ai/provider/update` | `ai:provider:update` | 编辑：`apiKey` 留空表示不改；改密钥会把健康状态重置为 `UNKNOWN` |
| POST | `/ai/provider/delete?id=` | `ai:provider:delete` | 删除：仍被场景路由（主/降级）引用时拒绝，并列出 `sceneCode` |
| POST | `/ai/provider/set-default?id=` | `ai:provider:update` | 设默认：先清掉其它行的 `is_default`；停用的提供商不允许设默认 |
| POST | `/ai/provider/test?id=` | `ai:provider:test` | 连通性测试：用库里这套配置真打一次（`ping` / `maxTokens=1`），写 `health_status` + `last_check_time` |
| GET | `/ai/model/list` | `ai:provider:view` | 模型配置列表（含停用项） |
| POST | `/ai/model/create` | `ai:provider:create` | 新增模型配置：`providerCode + modelCode` 唯一，未填的策略值用默认值 |
| POST | `/ai/model/update` | `ai:provider:update` | 编辑模型配置：提供商与模型编码不可改，其余字段可改并递增配置版本 |
| POST | `/ai/model/delete?id=` | `ai:provider:delete` | 删除模型配置（逻辑删除；提供商下仍有模型时提供商也不能删） |
| GET | `/ai/scene-route/list` | `ai:route:view` | 路由列表（带 `sceneName`） |
| GET | `/ai/scene-route/scenes` | `ai:route:view` | 场景下拉（`code` + `name`，来自 `AiScene` 枚举） |
| POST | `/ai/scene-route/save` | `ai:route:update` | 保存：`id` 空即新增，一个场景最多一条；`sceneCode` 不可改 |
| POST | `/ai/scene-route/delete?id=` | `ai:route:delete` | 删除：删完该场景回落到 `DEFAULT` → 注册表默认提供商 |

业务规则集中在校验层与应用服务里：编码唯一、默认唯一、默认提供商必须启用且不可直接停用/取消默认（需先把其他提供商设为默认）、被引用不可删；字段长度按表列宽校验；温度 0–1、`maxTokens` 1–8192、单价 ≥ 0、超时 1000–300000ms、重试 0–5 次（预留未接线）。请求 DTO 全部 `@CheckForm` + `implements Form`，文案走 `AiI18nKey`（中英两份）。每个方法显式 `@Permission(value = ..., userType = UserType.STAFF)`——方法级注解一旦存在类级不参与，只写 value 会丢掉员工身份校验。

### 4. 用户端会话与流式问答（C 端）

网关 `/api/ai/**` + **LOGIN**，Controller 挂在 `/conversation`。会话归属一律取登录态，接口不接收 `userId`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/ai/conversation/bootstrap` | 入口可用性、预置问题 |
| GET | `/ai/conversation/list` | 历史会话列表（按更新时间倒序） |
| GET | `/ai/conversation/detail?id=` | 会话详情（完整消息流） |
| POST | `/ai/conversation/delete?id=` | 删除会话（消息物理删 + Agent 检查点清理 + 账本正文；账单元数据保留） |
| POST | `/ai/conversation/chat/stream` | 发送消息，**SSE** 流式返回；`conversationId` 为空 = 新会话（服务端随首条消息创建，标题取首条消息截断，TODO 后续换 LLM 生成），真实 id 从首个 `meta` 事件拿回。没有「新建会话」接口——没发消息就不产生空会话 |

- **上下文**：同一用户同一会话稳定 `threadId`（`ai-chat/{userId}/{conversationId}`），Agent 状态跨轮累积在
  `GRAPH_THREAD` / `GRAPH_CHECKPOINT`；每轮只把本轮提问交给 `ReactAgent`，历史作为状态消息参与推理。
  **摘要压缩（模型级配置，落库 `yy_ai_model_config`）**：不同模型上下文长度不同，`context_window_tokens`、`context_messages`、
  `summary_enabled`、`summary_trigger_tokens`、`summary_keep_messages`、`summary_chars_per_token` 均按模型维护；
  状态内消息累计估算 token 达到该模型阈值时，由 `ConversationSummaryHook`（委托 SAA `SummarizationHook`）把较早对话压成摘要
  `SystemMessage` 写回状态，保留首条用户提问与最近 `summary_keep_messages`（默认 6 条 ≈ 3 轮，按整轮对齐到提问起头）完整问答；
  摘要失败/异常时保持原历史不压缩。摘要由 `RequestContextInterceptor` 折叠进最前面的系统提示，兼容厂商只看到一条 system。
  请求级 `context_messages`（默认 20，0 不限）为兜底窗口，首个提问与摘要始终保留；摘要调用复用所选模型，
  usage 计入本轮账本。H5 可在 `bootstrap.models` 选模型并通过 `chat/stream` 的 `modelId` 指定；
  未指定时沿用场景路由兜底（自动模型路由后续再做），命中同 `providerCode + model` 配置则沿用其策略，否则用默认值。
  `productId` 按消息携带，同一会话不同消息可指向不同商品，系统提示按轮注入。
- **执行**：`ReactAgentConversationAdapter` 内部装配 Spring AI Alibaba `ReactAgent`（工具等后续按需启用），
  首段输出前允许一次提供商降级（降级前恢复状态，避免重复追加提问）；检查点每轮只保留最近 `youyu.ai.conversation.checkpoints-retained`（默认 1）条。
- **同会话互斥**：同一会话已有回答在生成时，再发消息返回 `AI_CONVERSATION_BUSY`（删除会话同理）；多实例用 `RedisUtil.attemptInWatchdogLock` 按会话加锁（watchdog 自动续期），锁覆盖整个流式执行 / 删除首次提交之后。会话**不限制轮数**，`turn_count` 仅做展示计数，长会话上下文交给摘要压缩。
- **SSE 事件**：`delta`（增量文本）/ `sources`（引用来源，阶段 A 空数组）/ `done`（完整回答）/ `error`（用户可见提示）。
- **账本两段写**：开流前 `RUNNING` → `SUCCESS`；首 token 后中断 `PARTIAL`（并保留半截回答）；首 token 前失败 `FAIL`。降级成功时账本回填实际 `provider_code` / `model` 与对应单价、用量。
- **正文口径**：聊天消息存原文；账本正文默认不存（`youyu.ai.call-log.content-enabled=false`）。删会话会抹掉账本里这些调用的正文，并在事务提交后定向删除该会话的 Agent 检查点。
- **孤儿收尾**：进程被杀留下的 `RUNNING` 由 `AiStreamReaperTask` 定时收成 `FAIL(STREAM_ABANDONED)`（默认阈值 35 分钟、5 分钟一扫）。

完整接口与配置速查见 [快速参考](./快速参考.md)；代码组织见 [模块结构](./模块结构.md)。

## 六、调用方怎么接

**前端（管理端 / 商城 H5）**：直接打网关 `POST /api/ai/text/polish`，带登录态与网关签名头（`YY-UserId` / `YY-Digest` 等由前端请求拦截器统一加），不经任何后端服务转发。

**后端服务**：当前仓库内没有服务需要调 AI。真要调，HTTP 打网关（或直连 9010 并补身份头 + `YY-Digest`）即可，
不要新增内部 Feign 契约——`youyu-ai-api` / `youyu-ai-sdk` 仅作为预留骨架保留。

接入示例见 [商品服务的 AI 集成示例](../商品服务/AI集成示例.md)（前端直调版本）。

## 七、技术亮点

### 1. 灵活的 AI 提供商切换

提供商配置是业务数据，落在 `youyu_db.yy_ai_provider_config`，不写 YAML。所有厂商统一 OpenAI 兼容协议，新增一家就是页面上「新增提供商」，或后端插一行：

```sql
INSERT INTO yy_ai_provider_config
  (provider_code, display_name, base_url, model, api_key_cipher, enabled, is_default, timeout_ms, max_retries, config_version)
VALUES
  ('dashscope', '通义千问', 'https://dashscope.aliyuncs.com/compatible-mode/v1', 'qwen-plus', '<密文>', 1, 1, 30000, 2, 1);
```

`api_key_cipher` 是 `@EncryptedField` 加密后的密文，不是明文（正常走管理端页面写入，明文只在那一次请求里出现；SQL 兜底时可用 `FieldCryptoService#encrypt(plainKey, "ai.provider.api_key", false)` 生成）；主密钥 `youyu.crypto.master-key` 走环境变量。写入后管理端会调一次 `CacheSyncPublisher.publishCacheClean("ai", "config", "ai:config")` 让所有实例重载（不重启），不依赖 Nacos 刷新，也没有自建轮询兜底——CacheSync 底层是 Redis Stream + 消费者组 + ACK/重试，丢消息不会静默丢配置。运行时由 `ProviderCatalog` 按 `provider_code` 取配置、`AiChatClientRegistry` 按 `provider_code + config_version` 缓存 `ChatClient`（Caffeine，最多 32 个、空闲 30 分钟过期），默认 provider 只认 `is_default=1` 的那一个。

### 2. 客户端与配置缓存

- **ChatClient**：`AiChatClientRegistry` 按 `provider_code + config_version` 缓存，配一次用到底；改配置（版本号 +1）或点「测试」后自动重建
- **配置快照**：`ProviderCatalog` / `SceneRouteCatalog` 用 Caffeine 懒加载，CacheSync 广播后失效
- **不缓存回答**：同一个问题问两次就是两次计费，AI 输出没有确定性缓存的价值（润色结果也不该被复用）

### 3. 完善的降级策略

AI 服务不可用时返回友好错误信息，不影响主业务流程，并记录错误日志便于排查。超时默认 30 秒；当前重试由 OpenAI SDK 默认策略兜底（`max_retries` 预留字段暂未接线）。

### 4. DDD 架构实践

- **Interfaces**：Controller 层，处理 HTTP 请求
- **Application**：应用服务层，编排业务流程
- **Domain**：领域服务层，核心业务逻辑
- **Infrastructure**：基础设施层，AI 模型调用与持久化

### 5. 调用统计

- Token 取模型返回的真实 usage（`ChatResponse.getMetadata().getUsage()`），不再按字符数估算；模型不返回 usage 时记 0，不猜
- 成本按 provider 配置的单价计算，落 `cost_micros`（整数微元，1 微元 = 1e-6 元），单价单位是「分 / 千 token」
- 数据库两张表支撑监控：`yy_ai_call_record`（每次调用明细，含 `request_id` / 场景 / 模型 / token / 成本 / 状态 / 耗时 / `trace_id`）、`yy_ai_usage_stats`（按 `user_id + scene_code + stat_date` 聚合）
- 聚合口径：重算「今天 + 昨天」，先删后插，天然幂等（跨零点的记录可能落在前一天，所以顺带重算昨天）
- 触发方式：`interfaces/task/AiUsageStatsTask` 的 `@Scheduled`（默认启动 60s 后首跑，之后每 5 分钟一次；`youyu.ai.usage.rebuild-initial-delay-ms` / `rebuild-interval-ms` 可调），只负责调 `AiUsageStatsApplicationService#rebuildRecent()`，核心逻辑在应用层。触发属「协议」层，所以不挂在 Controller 上；上生产把 bootstrap 的 `@EnableScheduling` 去掉，用 xxl-job handler 调同一个应用服务方法即可
- 记账失败只打 error 日志，绝不影响用户的这次调用；调用正文默认不落库，可用 `youyu.ai.call-log.content-enabled` 打开并按长度截断

## 八、注意事项

1. **API Key 安全**：API Key 只以密文落库（`@EncryptedField`），读接口只回掩码；主密钥经环境变量 `YOUYU_CRYPTO_MASTER_KEY` 注入，禁止与密文同库、禁止提交仓库
2. **成本控制**：建议设置每日调用上限、单用户调用频率限制、预算告警通知
3. **内容合规**：AI 生成内容建议增加敏感词过滤与人工审核，保留调用日志便于追溯
4. **错误处理**：AI 服务可能因网络或配额问题失败，业务方需做好降级处理
5. **okhttp / okio 版本**：`spring-ai-openai` 传递 okhttp 4.12.1（okio 3.6.0），`opentelemetry-exporter-sender-okhttp` 传递 okhttp-jvm 5.3.2（要求 okio 3.16+），两者类名相同，不统一会抛 `NoSuchMethodError: Okio.socket`。根 pom 已把 `okio-jvm` 统一到 3.16.4（`${okio.version}`），升级 Spring AI 或 OTel 时别把这个覆盖删掉

## 九、常见问题

### Q1: 缓存会影响实时性吗？

- 缓存时间为 10 分钟，适合大多数场景
- 需要最新结果的场景可以清除缓存
- 可通过配置调整缓存时间

### Q2: 如何处理 AI 服务超时？

- 已设置合理的超时时间（默认 30 秒）
- 失败时返回友好错误信息
- 当前重试由 OpenAI SDK 默认策略兜底（`max_retries` 预留字段暂未接线）

## 十、后续规划

统一维护在 [AI模块规划](./AI模块规划.md)（任务编号、验收标准、优先级与明确不做的范围都以该文件为准），本文不复述。

## 相关文档

- [启动指南.md](./启动指南.md) - 环境准备与服务启动
- [模块结构.md](./模块结构.md) - 目录树与 DDD 分层说明
- [多模型配置指南.md](./多模型配置指南.md) - 多 AI 提供商配置
- [快速参考.md](./快速参考.md) - 速查卡片
- [Spring AI 官方文档](https://spring.io/projects/spring-ai)
- [阿里云通义千问文档](https://help.aliyun.com/zh/dashscope/)
- [OpenAI API 文档](https://platform.openai.com/docs)