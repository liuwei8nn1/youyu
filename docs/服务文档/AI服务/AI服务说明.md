# AI 服务说明

> 📖 **推荐阅读顺序**：本文件（能力、接口、配置与启动） → [模块结构](./模块结构.md)（代码组织与 ReactAgent 内部） → [技术选型](./技术选型.md)（版本矩阵与选型理由）
>
> 原《快速参考》《多模型配置指南》《启动指南》已并入本文，不再单独维护。

## 一、服务概述

YouYu AI Service 是一个独立的 AI 能力微服务，基于 Spring AI 框架实现，支持多种 AI 提供商（阿里云通义千问、OpenAI、硅基流动等）。

服务分两条独立用例线，不要混着写：

| 用例线 | 场景 | 入口 | 有没有历史/上下文 | 是否需要工具 |
| --- | --- | --- | --- | --- |
| 一次性文本 | 润色、生成 | `/text/polish`、`/text/generate` | 没有，一次一问一答 | 不需要 |
| 会话 | C 端流式问答 | `/conversation/chat/stream` | 有，同一会话复用 Agent 状态（状态级摘要压缩 + 模型级请求窗口，默认最近 20 条） | 已注册只读商品事实工具 `getProductFacts`；订单摘要仅 `ORDER` 意图受控注入系统提示 |

一次性文本是 `ChatClient.prompt().user(...).call()`，纯函数式；会话交给 Spring AI Alibaba 的 `ReactAgent`（`ReactAgentConversationAdapter` 装配，应用层只依赖 `ConversationAgent` 端口），上下文与执行现场在 Agent 状态（saver 检查点）里，系统提示、商品锚点与窗口裁剪在请求级拦截器完成。两条线都只走 `AiChatClientRegistry` 拿 ChatClient（同一家厂商同一配置版本复用同一个客户端）。

**当前能力**　商城「AI 助理」已接入知识库检索。正常回答完成时，H5 从 `sources` 展示参考来源，打开历史会话也能查看。管理端「平台运营 → AI 运行观测 → 会话追踪」可核对每轮检索规划、候选片段、实际注入的正文和模型调用记录。下一步按 [AI 模块规划](./AI模块规划.md) 建立评测集和自动化回归。

## 二、模块结构

```
youyu-ai/
├── youyu-ai-api/          # 预留契约骨架（AiI18nKey、润色 / 生成文本 DTO）
├── youyu-ai-impl/         # 业务实现（DDD 四层，含对外 REST 接口）
├── youyu-ai-sdk/          # 预留 SDK 骨架（当前无服务调用）
└── youyu-ai-bootstrap/    # 启动模块（配置 + 入口）
```

**当前不提供内部 Feign 提供方**：AI 能力由前端经网关直接调用（`/api/ai/**` + LOGIN），`youyu-ai-api` / `youyu-ai-sdk` 仅保留作预留骨架（`InternalAiController` 已删，无服务依赖）。详细目录树与分层说明见 [模块结构.md](./模块结构.md)。

## 三、技术栈

- **Spring Boot 4.1.3** · **Spring Cloud 2025.1.5** · **Spring Cloud Alibaba 2025.1.0.0**
- **Spring AI 2.0.3**（统一 OpenAI 兼容协议；通义千问走 DashScope compatible-mode）
- **Spring AI Alibaba agent-framework 2.0.3.0**（会话用 `ReactAgent` 执行，传递引入 graph-core；不引 starter / dashscope，不引入第二套 ChatModel）
- **Java 25** · **MyBatis Plus 3.5.18.1** · **Nacos**（配置中心 + 注册中心）
- **Redis**（缓存同步 / 分布式锁） · **PostgreSQL**（同库 `youyu_db`，含 pgvector 扩展）

> 版本矩阵与选型理由见 [技术选型.md](./技术选型.md)。

## 四、支持的 AI 提供商

1. **阿里云通义千问** — 推荐的 OpenAI 兼容接入（具体可用模型在「模型配置」中按 `provider_id + model_code` 维护）
   - 模型示例：qwen-turbo, qwen-plus, qwen-max
   - 接入方式：`base-url: https://dashscope.aliyuncs.com/compatible-mode/v1`（OpenAI 兼容端点，不依赖 DashScope 专有 SDK）
2. **OpenAI** — 模型如 gpt-3.5-turbo / gpt-4 / gpt-4o-mini
3. **硅基流动（SiliconFlow）** 等任意 OpenAI 兼容接口

所有提供商都通过同一个 OpenAI SDK 访问。配置分两层：`yy_ai_provider_config` 只保存接入地址、密钥、厂商标识等接入信息；每个具体模型的编码、上下文策略、单价保存在 `yy_ai_model_config`，一个提供商可配置多个模型。**不再有默认厂商与默认模型**，调用时由场景路由指定的模型或“排序第一的启用 CHAT 模型”决定。选型建议：中文场景推荐通义千问（成本低、中文处理好）；国际场景推荐 OpenAI；也可按场景混合使用。

## 五、核心功能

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
  "maxLength": 100,
  "hint": "突出性价比"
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

| 风格 | 说明 | 适用场景 |
| --- | --- | --- |
| `professional` | 专业正式 | 商务文档、技术说明 |
| `casual` | 轻松随意 | 社交媒体、聊天 |
| `marketing` | 营销推广 | 商品描述、广告文案 |
| `concise` | 简洁明了 | 摘要、简报 |

### 2. 文本生成 `POST /ai/text/generate`

- 支持自定义提示词、主题指定、长度（short / medium / long）与创造性程度控制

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

| 长度 | 说明 | 字数范围 |
| --- | --- | --- |
| `short` | 简短 | 100字以内 |
| `medium` | 中等 | 100-300字 |
| `long` | 详细 | 300字以上 |

**入参校验**（`@CheckForm` + `Form.validate()`，失败抛 `ClientFaultException` → **HTTP 400**，文案走 `AiI18nKey`，中英两份）：

| 字段 | 规则 |
| --- | --- |
| `prompt` | 必填，≤ 4000 字 |
| `topic` | 可选，≤ 200 字符（主题会拼进提示词，不设限等于绕过 prompt 上限） |
| `length` | 可选，`short` / `medium` / `long` |
| `temperature` | 可选，0–1；不传时取场景路由，仍为空则请求不下发 temperature |
| `maxTokens` | 可选，1–8192 |
| 润色侧 `originalText` | 必填，≤ 4000 字 |
| 润色侧 `style` | 可选，`professional` / `casual` / `marketing` / `concise` |
| 润色侧 `targetLanguage` | 可选，≤ 32 字符 |
| 润色侧 `maxLength` | 可选，1–20000 |
| 润色侧 `hint` | 可选，≤ 200 字（润色要求） |

> 路径是**前端视角**（网关 `/api/ai/**` + `StripPrefix=2`，Controller 挂在 `/text`）。一次性文本不建会话、不带历史，除业务参数外不拼任何上下文，也就不需要 agent。写入权限不由 AI 服务把关：润色结果只是文本，写回商品由商品保存接口自己鉴权（所以这两个端点不挂 `@Permission`）。

### 3. 配置管理（管理端）

网关 `/api/ai/**` → `ai-service`（`StripPrefix=2`），前端页面「平台运营 → AI 模型配置」（`youyu-admin/src/views/platform/aiProvider/index.vue`，含「提供商 / 模型配置 / 场景路由」三个页签）。下表是网关视角路径，Controller 实际映射为 `/provider/**`、`/model/**`、`/scene-route/**`。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| GET | `/ai/provider/list` | `ai:provider:view` | 列表（只回 `maskedApiKey` + `hasApiKey`） |
| GET | `/ai/provider/detail?id=` | `ai:provider:view` | 详情 |
| POST | `/ai/provider/create` | `ai:provider:create` | 新增：编码唯一（`^[a-z0-9_-]{1,64}$`），明文密钥必填，落库前加密；提供商不保存模型/默认/单价；可传 `vendor`（缺省 `CUSTOM`）与 `presetModels` 勾选预置模型，在同一事务内创建对应 CHAT 模型配置 |
| POST | `/ai/provider/update` | `ai:provider:update` | 编辑：`apiKey` 留空表示不改；`enabled` 省略保持原值；改密钥、`baseUrl` 或 `vendorParams` 把健康状态重置为 `UNKNOWN` 并清空检测时间 |
| POST | `/ai/provider/delete?id=` | `ai:provider:delete` | 删除：仍有模型配置时拒绝（先删该提供商下所有模型） |
| POST | `/ai/provider/test?id=` | `ai:provider:test` | 连通性测试：取该提供商下第一个启用的 CHAT 模型真打一次（`ping` / `maxTokens=1`），写 `health_status` + `last_check_time`；失败只回固定业务文案（`ai.provider.test.failed`），原始异常进服务端日志 |
| GET | `/ai/provider/vendors` | `ai:provider:view` | 厂商下拉（`code` / `displayName` / `defaultBaseUrl` / `customBaseUrl`，来自 `AiVendor` 枚举） |
| GET | `/ai/provider/preset-models?vendor=` | `ai:provider:view` | 该厂商的预置模型（编码 / 展示名 / 上下文窗口 / 单价，来自 `VendorPresetRegistry`）；`CUSTOM` 返回空 |
| GET | `/ai/model/list` | `ai:provider:view` | 模型配置列表（含停用项） |
| POST | `/ai/model/create` | `ai:provider:create` | 新增模型配置：`providerId + modelCode` 唯一，未填的策略值用默认值；CHAT 填输入/输出单价，EMBEDDING 的输入单价即向量单价 |
| POST | `/ai/model/update` | `ai:provider:update` | 编辑模型配置：提供商与模型编码不可改，其余字段（含单价）可改并递增配置版本 |
| POST | `/ai/model/delete?id=` | `ai:provider:delete` | 删除模型配置（逻辑删除）；被场景路由引用时拒绝 |
| GET | `/ai/scene-route/list` | `ai:route:view` | 路由列表（带 `sceneName`；`scene_code` 为 `DEFAULT` / `PRODUCT_DESC` / `PRODUCT_QA` / `KNOWLEDGE_PLAN`） |
| GET | `/ai/scene-route/scenes` | `ai:route:view` | 场景下拉（`code` + `name`，来自 `AiScene` 枚举） |
| POST | `/ai/scene-route/save` | `ai:route:update` | 保存：`id` 空即新增，一个场景最多一条；`sceneCode` 不可改；`modelId` 必须是存在且非 EMBEDDING 的 CHAT 模型 |
| POST | `/ai/scene-route/delete?id=` | `ai:route:delete` | 删除：删完该场景回落到 `DEFAULT` 路由；连 `DEFAULT` 也没有时取排序第一的启用 CHAT 模型 |

业务规则集中在校验层与应用服务里：编码唯一、被模型或路由引用不可删；场景路由只引用 CHAT 模型；字段长度按表列宽校验；温度 0–1、`maxTokens` 1–8192、单价 0–1000000、超时 1000–300000ms、批量向量化重试 0–5 次。请求 DTO 全部 `@CheckForm` + `implements Form`，文案走 `AiI18nKey`（中英两份）。每个管理端方法显式 `@Permission(value = ..., userType = UserType.STAFF)`——方法级注解一旦存在类级不参与，只写 value 会丢掉员工身份校验。

### 4. 用户端会话与流式问答（C 端）

网关 `/api/ai/**` + **LOGIN**，Controller 挂在 `/conversation`。会话归属一律取登录态，接口不接收 `userId`。

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/ai/conversation/bootstrap` | 入口可用性、预置问题、可选模型列表 `models`（仅启用且所属提供商可用的 CHAT 模型，`available` 只检查配置，不发起模型请求） |
| GET | `/ai/conversation/list` | 历史会话列表（按更新时间倒序，默认 50 条） |
| GET | `/ai/conversation/detail?id=` | 会话历史，含消息、思考内容、来源与工具调用摘要 |
| GET | `/ai/conversation/message/tool-calls?messageId=` | 校验消息归属后，读取该轮完整工具调用记录 |
| POST | `/ai/conversation/delete?id=` | 删除会话及消息、轮次和工具记录，清理 Agent 检查点与账本正文，保留账本统计元数据 |
| POST | `/ai/conversation/chat/stream` | 发送消息，**SSE** 流式返回；body `{ conversationId?, text, productId?, modelId?, retryTurnId? }`；`conversationId` 为空 = 新会话（服务端随首条消息创建，标题取首条消息截断 ≤200 字，真实 id 从首个 `meta` 事件拿回）；`text` 必填，最多 4000 字。重试时还需同时传 `conversationId` 和 `retryTurnId`，实际提问从原消息读取、商品 ID 从原轮次 `context_snapshot` 读取；没有「新建会话」接口 |

**SSE 事件帧**（`data` 是 JSON）：

```
event: meta            data: {"conversationId":123,"turnId":456}   # 第一个事件；新会话从这里拿真实 id，turnId 用于失败后重试同一轮
event: reasoning_delta data: {"text":"思考增量文本"}   # 思考内容增量（后端已兼容 provider 累计口径，只推新增部分）
event: delta           data: {"text":"增量文本"}
event: tool_call       data: {"callIndex":1,"toolCallId":"...","toolName":"...","arguments":"{...}"}
event: tool_result     data: {"callIndex":1,"toolCallId":"...","toolName":"...","status":1,"errorCode":null,"elapsedMs":12,"result":"...","truncated":false}
event: sources         data: {"sources":[...]}       # 本轮检索到的引用来源；无片段时为空数组
event: done            data: {"answer":"完整回答","messageId":123}  # messageId 可选，用于流式结束后展开截断工具结果
event: error           data: {"message":"用户可见的提示"}
```

`sources` 元素结构（SSE 与消息表共用）：`{ index, docId, chunkId, title, sectionPath, snippet, effectiveAt }`，`index` 从 1 起、与系统提示里的 `[1]` 编号一致，`snippet` 取切片正文前 80 字；`GET /ai/conversation/detail` 的 `sources` 也是同一结构数组（历史无来源时为空数组）。

客户端识别上述事件，未知事件忽略；`error` 之后连接关闭。业务异常（无权 / 同会话正在生成）透传自己的文案，技术异常统一「AI 服务暂不可用」。前端接入用 `fetch` + `ReadableStream` 逐块解析 `event:` / `data:` 行（`EventSource` 只支持 GET，这里必须用 POST）。

- **上下文**：同一用户同一会话稳定 `threadId`（`ai-chat/{userId}/{conversationId}`），Agent 状态跨轮累积在 `graphthread` / `graphcheckpoint`（SAA `PostgresSaver` 自建，小写）；每轮只把本轮提问交给 `ReactAgent`，历史作为状态消息参与推理。
  **摘要压缩（模型级配置，落库 `yy_ai_model_config`）**：`context_window_tokens`、`context_messages`、`max_model_calls_per_run`、`summary_enabled`、`summary_trigger_tokens`、`summary_keep_messages`、`summary_chars_per_token` 均按模型维护（`max_model_calls_per_run` 默认 10，是单次用户提问内最多模型迭代次数，工具循环按需调整；小于 2 时本轮不启用商品工具、最后一次允许的模型调用清空工具定义，见下文执行段）；状态内消息累计估算 token 达阈值时，由 `ConversationSummaryHook`（委托 SAA `SummarizationHook`）把较早对话压成摘要 `SystemMessage` 写回状态，保留首条用户提问与最近 `summary_keep_messages`（默认 6 条 ≈ 3 轮，按整轮对齐）完整问答；摘要输入会过滤已完成轮次的商品工具调用与响应，避免旧商品事实被压进长期摘要；摘要失败/异常保持原历史不压缩；若当前轮之前没有可安全压缩的历史（`summary_keep_messages` 裁剪点会落进当前轮提问及工具调用链，如首轮连续调用工具触发阈值），或待压缩区域除已有摘要外没有任何新增历史时，直接跳过摘要，当前轮工具链整段保留、也不对已有摘要反复压缩。摘要由 `RequestContextInterceptor` 折叠进最前面的系统提示，兼容厂商只看到一条 system。请求级 `context_messages`（默认 20，0 不限）为兜底窗口，首个提问与摘要始终保留；摘要调用复用所选模型，usage 计入本轮账本。
  H5 可在 `bootstrap.models` 选模型并通过 `chat/stream` 的 `modelId` 指定；未指定为自动模式，由 `ModelSelectionService.resolveScene` 解析：场景路由模型可用则用，否则按排序取第一个可用 CHAT 模型。温度 / `maxTokens` 取场景路由覆盖；温度留空时请求不下发 `temperature`（由模型自身默认决定，兼容不支持该参数的模型），上下文与摘要策略取实际执行模型自身的配置。`productId` 按消息携带，同一会话不同消息可指向不同商品，系统提示按轮注入商品锚点并触发商品工具；轮次结束时把商品 ID 与本轮检索范围写入 `yy_ai_turn.context_snapshot`（`productId` + `kbIds`），消息表不再存 `product_id`，会话详情 / 会话跟踪里消息的 `productId` 从快照回填。
  **订单上下文（2026-12-18，2027-01-01 收窄）**：仅当规划意图为 `ORDER` 时，通过 `OrderFeignClient.listByUser`（内部只读接口 `/internal/orders/listByUser`，2s 读超时）拉取当前登录用户最近 10 条订单摘要，由 `OrderContextProvider` 格式化后拼进本轮系统提示；非订单问题与规划失败降级为 `UNKNOWN` 时均不拉取，避免闲聊等非订单问题因知识库故障被附带订单上下文。`userId` 只来自 Controller 登录态，DTO 白名单明确不含收货地址/电话/支付流水号，订单服务按 `user_id` 过滤。拉取失败静默降级为空字符串，不阻塞对话；订单摘要不写会话消息、不写 Agent 状态。
- **知识库检索**　`KnowledgeQueryPlanner` 使用 `KNOWLEDGE_PLAN` 场景，结合当前问题和最近 3 轮历史问答判断意图与是否需要检索；规划提示同时注入**当前用户可访问知识库清单**（`KnowledgeCatalogProvider` 按 ACL 或评测范围解析，含库名、说明与少量 READY 资料标题，最多 8 个库；单文档范围只展示该文档自己的标题，不做同库串扰），暂不让规划器输出选库，只辅助判断是否检索与改写方向。历史回答仅供理解上下文。需要检索时，`KnowledgeRetriever` 用改写查询生成向量，以关键词或改写查询分词进行词项检索，按 RRF 融合并裁剪。规划失败时直接检索原问题，轮次的 `degraded_code` 记录 `PLAN_FAILED`，规划解析失败日志只记 `turnId` 与异常类型、不记录模型输出正文。检索异常记 `RETRIEVE_FAILED`，单通道降级原因见第 5 节。**范围解析 / 清单构建异常**同样降级（不检索、快照 `needRetrieval=false`、按 `PLAN_FAILED` 回退直答，不越过 ACL，也不会把整轮打断），降级日志只记会话 / 轮次与异常，不打印用户问题；轮次快照 `context_snapshot.kbIds` 记录完整检索范围，不随清单展示上限（8 个）截断；清单只按需要展示的库 ID 查询元信息（已知范围查前 8 个 ID，全量范围先查全部 ID 再查前 8 个），资料标题在 SQL 层只投影 `kb_id + title` 并映射为独立轻量 `KnowledgeDocTitle`，不复用完整资料转换器（避免未查询列拆箱异常导致清单构建失败、检索静默降级）。
- **证据与回答**　入选片段通过 `<reference>` 临时注入本轮系统提示，不写 Agent 检查点。意图为 `POLICY` 或 `UNKNOWN` 且无片段时，提示要求模型对政策问题说明未查到依据。系统提示含「能力边界」段：本轮可依据的只有政策片段、商品工具返回（名称 / 卖点描述 / 是否上架 / 是否有货）与订单摘要，明确禁止承诺查规格参数、类目、物流轨迹、售后进度、开票、运费险、积分或会员中心。`yy_ai_turn.selected_chunks` 保留实际注入的正文，`candidate_chunks` 保存候选与融合信息。消息与 SSE 的 `sources` 提供来源摘要，评测时还需核对回答是否符合原文。
- **执行**：`ReactAgentConversationAdapter` 内部装配 Spring AI Alibaba `ReactAgent`，注册只读商品事实工具 `getProductFacts`（`ProductFactsTool`：商品 ID 只从请求上下文 metadata 读取，不经过模型；出参只含名称 / 卖点描述（截断 300 字）/ 是否上架 / 是否有货；查不到与异常返回固定引导文案，不抛错）；可用 `youyu.ai.tool.product-facts.enabled` 关闭（关闭时系统提示同步改为「没有可用的商品查询工具」，不声称可查商品），单工具单轮 / 单轮总调用次数有上限；商品 Feign 在 `application.yml` 的 `spring.cloud.openfeign.client.config` 下（与 nacos 平级）单独配置短超时（连接 1s / 读取 2s），超时快速失败后降级为固定提示。**模型调用预算与工具联动**：`maxModelCallsPerRun < 2` 时（例如配置为 1）不注册商品工具，系统提示同步关闭商品查询能力；请求拦截器按本轮调用顺序递增预算，最后一次允许的模型调用清空工具定义，让模型基于已有信息生成最终回答；`ModelCallLimitHook` 与工具调用硬上限仍保留作为兜底。工具入参 / 结果落库与推送 SSE 前经 `ToolPayloadPolicy` 白名单脱敏（当前只登记 `getProductFacts` 的正常结果；未登记工具结果、以及**任何**工具的错误响应 / 异常文本 / 超时详情一律只落固定占位 `[工具执行失败]` / `[工具执行超时]`，不落原文；工具内部降级不抛异常时通过同线程提示码把账本记为 FAIL/TIMEOUT，不记成功）。工具定义随本轮模型选项传递给模型（否则 SAA 节点侧工具不可用）；执行前按策略校验入参：白名单无参工具只接受空参数（null / 空串 / JSON null / 空对象 / 全空值）并统一归一为 `{}` 再执行，非法 JSON、数组或非空对象直接返回固定 `[工具参数无效]`（SSE / 账本与返回模型的错误语义一致）、不进入框架参数绑定也不调用工具；框架 `ToolExecutionExceptionProcessor` 改为只返回固定占位并通过同线程提示码记为失败，`isError()` 错误响应也不回传原文给模型 / 检查点；执行中抛出异常同样只落固定占位。检查点持久化边界由 `SanitizingCheckpointSaver` 装饰 `BaseCheckpointSaver`，在每次 `put()` 时清理待保存状态副本中的白名单无参工具调用入参为 `{}`（不修改正在执行的图状态，原始参数仍交给 `ToolCallInterceptor` 校验是否执行；`GraphCheckpointConfig` 与适配器均做幂等包装，覆盖框架 `_AGENT_MODEL_` / afterModel / `_AGENT_TOOL_` 等中间检查点写入，多检查点保留也不残留非法参数；删除会话清理检查点先经 `SanitizingCheckpointSaver.unwrap` 解包校验底层为 `PostgresSaver` 再定向删除 `graphthread`）；`ToolCallHistorySanitizerHook` 继续在模型调用前清理进入模型历史的白名单无参工具调用入参。请求级上下文组装会过滤已完成轮次的商品工具调用与对应响应（商品上下文只对当前消息生效，历史正常问答保留，当前轮工具链完整保留），避免同一会话切换商品后旧商品事实进入下一轮模型请求。Agent 外层输出流超时 = 提供商 `timeout_ms` + 单轮工具总调用上限 × `youyu.ai.tool.outer-timeout-allowance-ms`（默认每调用 3000ms），用于覆盖合法工具等待，模型请求自身仍按 `timeout_ms` 超时；外层超时 / 异常退出时对已开始未完成的工具调用按 `TIMEOUT` 收尾并补发一次 `tool_result`，同时关闭采集器忽略迟到回调，避免记录丢失或重复事件。请求级窗口裁剪以最后一个用户提问为界，整段保留当前提问 + 工具调用链（assistant tool_calls → tool 响应），不拆配对；摘要压缩同样不越过当前轮提问。已执行过工具调用后模型再失败按 `PARTIAL` 保留工具调用记录。重试与普通新轮次都在状态切换（`tryIncrementRetry` / `insertRunning`）之前完成所有只读查询（含原消息、原轮快照与历史消息），避免读取异常把轮次卡在 RUNNING；普通新轮次的 `insertRunning` 与用户消息保存在同一短事务内，提交后再发送 `meta` 事件，任一写入失败整体回滚，不会留下没有用户消息的 RUNNING 轮次（事务不包含检索、模型调用或 Feign 请求）。单轮调用失败不自动切换备用模型（没有降级链路）：首段输出前失败时适配器把 Agent 状态恢复到本轮调用前再抛出，轮次落 `FAIL`，由用户在 H5 重试；吐字后中断落 `PARTIAL` 并保留半截回答，不再重试。检查点每轮只保留最近 `youyu.ai.conversation.checkpoints-retained`（默认 1）条。
- **轮次重试**：H5 仅在最后一条助手消息报错、已获得轮次 ID 且无正文、思考及工具调用时提供重试入口，主动停止除外。请求带 `retryTurnId` 时复用原轮次与原用户消息（不新建轮次、不重复保存用户消息）：校验该轮属于当前用户与会话、是该会话最后一轮、状态为 `FAIL` 且不是 `SAVE_FAILED`、没有任何工具调用记录，成功后切 `RUNNING`、清空错误码、写入本次 `trace_id` 并 `retry_count + 1`，单轮最多 5 次，超限报 `AI_RETRY_LIMIT_EXCEEDED`。重试时每次请求都重新解析目标模型：自动模式重算路由（场景路由模型此时可用则用，否则按排序取第一个可用模型），手选模型则使用当前请求的 `modelId`（用户可在 H5 自行切换后再重试）。
- **同会话互斥**：同一会话已有回答在生成时，再发消息返回 `AI_CONVERSATION_BUSY`（删除会话同理）；多实例用 `RedisUtil.attemptInWatchdogLock` 按会话加锁（watchdog 自动续期），锁覆盖整个流式执行 / 删除提交之后。会话**不限制轮数**，`turn_count` 仅做展示计数，长会话上下文交给摘要压缩。
- **账本两段写**：开流前 `RUNNING` → `SUCCESS`；首 token 后中断 `PARTIAL`（并保留半截回答）；首 token 前失败 `FAIL`。每个实际模型调用按事实记一条 `call_type=chat` 记录，摘要调用单独记 `call_type=summary`，失败调用的 usage 与 errorCode 保留；客户端停止生成/断开 SSE 会取消模型生成并按已产生的半截内容走 `PARTIAL`。轮次状态与 assistant 消息同事务保存：消息保存失败时轮次记 `FAIL(SAVE_FAILED)`，不会标成 `SUCCESS` / `PARTIAL`。
- **正文口径**：聊天消息存原文；账本正文默认不存（`youyu.ai.call-log.content-enabled=false`）。删会话会抹掉账本里这些调用的正文，并在事务提交后定向删除该会话的 Agent 检查点。
- **孤儿收尾**：进程被杀留下的 `RUNNING` 由 `AiStreamReaperTask` 定时收成 `FAIL(STREAM_ABANDONED)`（默认阈值 35 分钟、5 分钟一扫），只结算账本、不清理检查点。

**会话与服务端配置项**（`youyu-ai-bootstrap/src/main/resources/application.yml` / Nacos；当前代码用到的前缀 `youyu.ai.*`）：

| 配置键 | 默认 | 说明 |
| --- | --- | --- |
| `youyu.ai.conversation.checkpoints-retained` | `1` | 每会话保留的最新检查点条数（控制 `graphcheckpoint` 增长） |
| `youyu.ai.stream.orphan-timeout-ms` | `2100000` | RUNNING 超过该时长视为孤儿（必须大于 SSE 超时 30 分钟）；收尾只把账本记成 `FAIL(STREAM_ABANDONED)`，**不清理**检查点 |
| `youyu.ai.stream.reap-interval-ms` | `300000` | 孤儿扫描间隔（5 分钟） |
| `youyu.ai.stream.reap-initial-delay-ms` | `60000` | 启动后首次扫描延迟 |
| `youyu.ai.call-log.content-enabled` | `false` | 是否在**账本**里记对话正文；聊天记录本身不受影响，永远存原文 |
| `youyu.ai.tool.sse-result-max-chars` | `2048` | SSE 与会话详情中工具结果的展示长度上限，完整记录按消息查询 |
| `youyu.ai.tool.product-facts.enabled` | `true` | 是否注册只读商品事实工具 `getProductFacts`（关闭后 Agent 不带任何业务工具） |
| `youyu.ai.tool.max-calls-per-tool` | `2` | 单轮提问内同一工具最多被调用次数（工具循环上限） |
| `youyu.ai.tool.max-total-calls-per-turn` | `4` | 单轮提问内所有工具调用总次数上限 |
| `youyu.ai.tool.outer-timeout-allowance-ms` | `3000` | 每个工具调用预留给 Agent 外层输出流超时的等待预算（外层超时 = 提供商 `timeout_ms` + 单轮工具总上限 × 该值；模型请求自身仍按 `timeout_ms` 超时） |
| `youyu.ai.call-log.content-max-length` | `2000` | 账本正文截断长度 |
| `youyu.ai.usage.rebuild-initial-delay-ms` | `60000` | 用量日聚合首跑延迟 |
| `youyu.ai.usage.rebuild-interval-ms` | `300000` | 用量日聚合间隔（重算今天 + 昨天，先删后插） |

> 用量日聚合**不是接口**，是 `interfaces/task/AiUsageStatsTask` 里的 `@Scheduled`；上生产把 `@EnableScheduling` 关掉、换成 xxl-job 触发 `AiUsageStatsApplicationService#rebuildRecent()` 即可。上下文与摘要参数已改为**模型级配置**（`yy_ai_model_config`），见下一节。

### 5. 知识库管理（管理端）

网关 `/api/ai/knowledge/**` → `ai-service`（`StripPrefix=2`），Controller 映射 `/knowledge/**`；管理端页面「平台运营 → 知识库」（`youyu-admin/src/views/platform/knowledge/index.vue`，含「资料列表 / 检索调试」两个页签）。仅员工（`@Permission(..., userType = UserType.STAFF)`），权限码 `ai:knowledge:{view,create,update,delete}`（检索调试复用 `ai:knowledge:view`，不单开权限码）。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| POST | `/ai/knowledge/upload` | `ai:knowledge:create` | 上传登记：先走文件服务 presign/put/confirm（`businessType=ai-policy`）拿 `fileId`，再调本接口；校验归属（`/internal/file/owned`）、扩展名（`txt / md`）、大小（≤ 10MB）、非空、SHA-256 内容指纹去重（并发唯一键冲突同样转业务错误）；文档级切块参数可选 `targetChars`（50–2000，目标长度）/ `maxChars`（100–4000，上限）/ `overlapChars`（0–500，需小于目标长度）/ `minChars`（0–500，不大于目标长度），未传按默认值或按上限 80% 推导并**解析后快照落库**；TXT 另可选 `txtSeparator`（≤ 32 字，`\n / \t / \r` 转义）与 `maxTokens`（50–2000，按 1 token≈2 字符换算成上限与目标，与 `targetChars / maxChars` 互斥），md 传这两项直接 400；扩展名白名单取 `DocumentNormalizerRegistry` 注册集合；落 `PENDING`，返回 `{ docId, status }` |
| GET | `/ai/knowledge/list` | `ai:knowledge:view` | 全部资料摘要（按 `update_time DESC`），含 `status / errorCode / errorMessage / chunkCount / processedChunks / totalChunks / embeddingModel / stale`；`stale=true` 表示向量模型与当前启用的 EMBEDDING 模型不一致、待重新向量化 |
| GET | `/ai/knowledge/detail?id=&page=&size=` | `ai:knowledge:view` | 详情：资料信息（含本篇有效切块参数 `targetChars / maxChars / overlapChars / minChars`）+ 归一化 `rawTextPreview`（前 2000 字）+ 分页切片预览（正文前 300 字）；`page < 1` 归一为 1，`size` 默认 20、上限 100 |
| POST | `/ai/knowledge/reprocess?id=` | `ai:knowledge:update` | 重新处理（仅 `READY / FAILED`）：CAS 置 `PENDING`；处理链路按现状分支——`reparse_requested=1` 或 `raw_text` 为空回源文件重新归一化，`chunk_config_hash` 不一致或没有切片用 `raw_text` 重切，否则只重算向量 |
| POST | `/ai/knowledge/reparse?id=` | `ai:knowledge:update` | 重解析（仅 `READY / FAILED`）：CAS 置 `PENDING` + `reparse_requested=1`，强制回源文件重新归一化、切块、向量化；失败时保留旧 `raw_text` 与旧切片 |
| POST | `/ai/knowledge/chunk-config` | `ai:knowledge:update` | 修改切块参数并重新切块（仅 `READY / FAILED`）：body `{ id, targetChars, maxChars, overlapChars, minChars }`，**四项均必填**（入口校验范围与相互关系，全量覆盖）；覆盖资料保存的有效参数、清空 TXT `maxTokens`、CAS 置 `PENDING` 并保留旧指纹，由处理链路按 `raw_text`（为空则回源）重切并重新向量化，返回 `{ status: PENDING }` |
| POST | `/ai/knowledge/stop?id=` | `ai:knowledge:update` | 停止处理（仅 `PROCESSING`）：`chunk_count > 0` 恢复 `READY` 并保留旧切片，否则 `FAILED(CANCELLED)`；worker 在下一批 embedding 前发现状态变化即退出、不写切片（当前批次无法中途打断） |
| POST | `/ai/knowledge/reembed` | `ai:knowledge:update` | 重新向量化：body `{ docIds?: number[] }`，为空 = 全部 `stale` 资料；只重算向量、不重切；只处理 `READY / FAILED` 且 `chunkCount > 0` 的资料，返回 `{ queued }` |
| POST | `/ai/knowledge/delete?id=` | `ai:knowledge:delete` | 删除资料：同一事务内逻辑删资料 + 物理删全部切片（含向量列）；不删文件服务源文件 |
| POST | `/ai/knowledge/debug` | `ai:knowledge:view` | 检索调试台：body `{ query(≤500), mode: LEXICAL / VECTOR / HYBRID, lexicalStrategy?: BM25 / TS_RANK, vectorTopK?, lexicalTopK?, fusionTopK?, maxDistance?, docId? }`；返回词元、两路命中、RRF 融合（含两路名次）、按 `maxPerDoc / maxContextChars` 裁剪后的 `selected`、耗时与降级原因码；`topK` 上限 50（常量），`maxDistance` 0–2 |

**处理链路（`AiKnowledgeIngestTask` + `AiKnowledgeIngestService`）**

- **异步触发**：DB 轮询 + 虚拟线程，不引 MQ；每 5 秒看空闲槽位，认领数量 = 空闲槽位数（`FOR UPDATE SKIP LOCKED`，多实例安全），启动后首次轮询延迟固定 15 秒，**不做 PROCESSING 超时收尾**。
- **归一化（`DocumentNormalizerRegistry` 按扩展名分发，首版 `txt / md`，PDF / DOCX 后置留扩展点）**：TXT 走 UTF-8 优先 / GBK 回退 + 第X章 / 一、编号标题识别；MD 严格 UTF-8 + 图片 / 链接 / HTML 行内清洗 + setext 转 ATX + 标题封顶三级；清洗规则拆成独立 `TextCleanStep`（换行 / 不可见字符 / 全角结构字符 / 页码 / 重复页眉 / 空行等），由 `TextCleanPipeline` 组合，**代码围栏内保持原样**；保守归一不做全量 NFKC、不转换中文标点。
- **切块（`MarkdownChunker` + `KnowledgeChunkPolicy`）**：按标题分节（`sectionPath` 用 `>` 连接），表格整块不拆、超长表格跨片重复表头，代码围栏内 `#` 不当标题；重叠、末片合并。代码只保留默认模板（目标 400 / 上限 500 / 重叠 60 / 最小 50，版本 `VERSION=1`），**实际参数按资料保存**：上传时解析有效值，未传字段按默认值 / 上限 80% 推导，并用目标长度收敛默认重叠与最小长度；TXT `maxTokens` 仅作快捷换算（`CHARS_PER_TOKEN=2`）且与显式目标 / 上限互斥。`chunk_config_hash` 只由版本 + 本篇有效参数 + `txtSeparator` 计算，不随全局默认值漂移。
- **向量化（`KnowledgeEmbeddingAdapter`）**：按批调用当前唯一启用的 EMBEDDING 模型；单批切片数为代码常量 16，超时 / 5xx / 429 按 `AiProviderConfig.maxRetries` 走重试；批次被 400 / 413 / 422 拒绝时自动拆半；严格校验返回条数、index 覆盖与 1024 维；成功 / 失败都落账本（`call_type=embedding`，`KNOWLEDGE_INGEST`），失败保留已消耗 token。
- **提交与进度**：每批前回调 `KnowledgeIngestProgress` 校验状态并查询停止，每批后更新 `processed_chunks / total_chunks`；最后在一个短事务内「删旧切片 + 批量插新切片（INSERT SQL 用 `pdb.jieba` 显式计算 `search_vector`）+ `markReady`」，`markReady` 带 `status='PROCESSING'` 条件、命中 0 行回滚整个事务，不留孤儿切片。
- **状态机**：`PENDING → PROCESSING → READY / FAILED`；所有状态迁移带 CAS 条件。失败时 `chunk_count > 0` 恢复 `READY`（保留旧切片）否则 `FAILED`，并写 `error_code`；前端 `errorMessage` 由后端按当前 Locale 渲染。失败码：`PARSE_FAILED / EMPTY_TEXT / TOO_LONG / EMBED_FAILED / EMBED_NOT_CONFIGURED / CANCELLED / INTERNAL_ERROR`；归一化后有效字符 `< 20` 判 `EMPTY_TEXT`、`> 200000`（常量）判 `TOO_LONG`，均在 embedding 前拦截。

**检索核心（`KnowledgeRetriever`，调试台与阶段二对话共用）**

- **词项通道**：生产固定 BM25（ParadeDB `pg_search`；调试台可传 override 对比 TS_RANK；`search_vector` + GIN + `ts_rank_cd`），统一用数据库 `pdb.jieba` 分词；查询词元过滤标点与停用词（调优配置 `stopwords`）；只要求资料 `READY` 且未删除，**不按 `embedding_model` 过滤**（模型停用 / 切换后仍可词项召回）。
- **向量通道**：当前启用的 EMBEDDING 模型生成 query 向量（独立超时 `query-embed-timeout-ms` 默认 5s，不重试），pgvector `<=>` 精确扫描，只检索 `READY` 且 `embedding_model` 等于当前模型、距离 ≤ `vectorMaxDistance`（默认 0.35，占位值，阶段三校准）的切片。
- **融合与裁剪**：Java 侧 RRF（常数 `60`）融合两路 → `fusionTopK`（默认 8）；`selectForContext` 按 RRF 顺序裁剪：单资料最多 `maxPerDoc`（默认 3）条、总预算 `maxContextChars`（默认 3000）字符，超预算切片跳过、不截断正文。
- **调优配置读表**：`KnowledgeRetriever` 通过 `MetaClient#getDefault(MetaType.AI_KNOWLEDGE_RETRIEVE)` 读取 `yy_meta` 平台默认层（`domain=ai`, `merchant_id=-1`），**单次检索只读一次**并复用给裁剪；未配置（MetaClient 返回 `null`，含远程不可达）时用 `KnowledgeRetrieveConfig` 代码默认值，反序列化 / 类型漂移等异常不吞、直接上抛。该类型标记为平台默认层专属（商户层 `create / update` 拒绝，仅 `/meta/default/save` 可写），修改后台「平台运营 → 默认配置」即时生效，不需要重启。
- **降级**：query embedding 未配置 / 提供商不可用 / 超时 / 向量 SQL 失败只记 warn 并降级为仅词项通道，返回原因码（`NO_EMBEDDING_MODEL / PROVIDER_UNAVAILABLE / QUERY_EMBED_FAILED / VECTOR_SEARCH_FAILED / LEXICAL_TOKENIZE_FAILED / LEXICAL_SEARCH_FAILED`）；词项通道失败同理标 `degraded`。
- **账本**：query embedding 记 `KNOWLEDGE_QUERY`（`call_type=embedding`），成功失败都落账；两个场景为知识库常量（`KnowledgeErrorCode`），不进 `AiScene` 枚举。

**库表与模型配置**

- `yy_ai_knowledge_doc`：资料主表（`title / file_name / file_id / file_ext / file_size / content_hash / status / chunk_count / error_code / effective_at / embedding_model / raw_text / chunk_config_hash / reparse_requested / txt_separator / max_tokens / target_chars / max_chars / overlap_chars / min_chars / processed_chunks / total_chunks`），未删除资料按 `content_hash` 唯一（重复上传拒绝）。
- `yy_ai_knowledge_chunk`：切片表（`doc_id / chunk_index / title / section_path / content / search_vector tsvector / embedding vector(1024)`），`(doc_id, chunk_index)` 唯一，物理删除；`search_vector` 由写入 SQL 显式计算，不使用触发器 / 生成列；依赖 `pg_search` 扩展（`pdb.jieba`）与 `pgvector`。
- 模型侧：`yy_ai_model_config.model_type` 取 `CHAT / EMBEDDING`，`EMBEDDING` 全局只允许启用一条（写入口分布式锁内校验、读取 `LIMIT 1`），维度固定 1024、单价使用 `input_price_per_1k`（向量单价，输出单价为 0）；`EMBEDDING` 不出现在 H5 模型选择器、也不能被 `modelId` 传进会话。切换 EMBEDDING 模型后旧资料 `stale=true`，需在知识库页面「重新向量化」。
- **运行参数**（`youyu-ai-bootstrap/src/main/resources/application.yml` / Nacos，`KnowledgeProperties`）只保留部署相关项：

| 配置键 | 默认 | 说明 |
| --- | --- | --- |
| `process-poll-interval-ms` | `5000` | PENDING 轮询间隔（首次轮询延迟固定 15 秒） |
| `process-concurrency` | `2` | 并发工作槽位数（认领数量 = 空闲槽位数） |
| `query-embed-timeout-ms` | `5000` | 检索时 query embedding 超时，超时降级为仅词项 |

- **代码常量 / 派生**：上传大小上限 10MB、归一化最大有效字符 200000、embedding 单批 16、调试台 topK 上限 50、生产词项策略 BM25、RRF `k=60`；扩展名白名单由 `DocumentNormalizerRegistry` 注册集合派生；切块默认模板与校验范围在 `KnowledgeChunkPolicy`；embedding 重试次数复用 `AiProviderConfig.maxRetries`。
- **检索调优**（`yy_meta` 平台默认层，`domain=ai` / `merchant_id=-1` / `MetaType.AI_KNOWLEDGE_RETRIEVE`，值类型 `KnowledgeRetrieveConfig`，后台「平台运营 → 默认配置」维护）：`vectorTopK` / `lexicalTopK` / `fusionTopK`（1–50）、`vectorMaxDistance`（0–2）、`maxPerDoc`（1–10）、`maxContextChars`（200–20000）、`stopwords`（每条 1–32 字、最多 500 个）。未配置（返回 `null`）时用代码默认值（20 / 20 / 8 / 0.35 / 3 / 3000 / 默认中文停用词表）；该类型仅平台默认层可写（写入侧 `validate()` 保证合法），读取走 `MetaClient#getDefault`，读取异常直接上抛。

> 调试台直接检索指定查询。商城问答先通过 `KNOWLEDGE_PLAN` 判断是否检索并改写问题，排查两者结果差异时可先核对会话追踪中的改写查询和关键词。

### 6. AI 运行观测（管理端，只读）

网关 `/api/ai/observability/**` → `ai-service`（`StripPrefix=2`），Controller 映射 `/observability/**`；管理端页面「平台运营 → AI 运行观测」（`youyu-admin/src/views/platform/aiObservability/index.vue`，含「调用账本 / 用量统计 / 会话追踪」三个页签）。仅员工，统一权限码 `ai:trace:view`，不提供任何修改/删除入口；调用正文是否返回由 `youyu.ai.call-log.content-enabled` 落库开关决定。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| POST | `/ai/observability/call-record/page` | `ai:trace:view` | 调用账本分页（不含请求/响应正文）；支持用户、会话、轮次、场景、提供商、调用类型、模型、状态、traceId、时间范围筛选 |
| GET | `/ai/observability/call-record/detail?id=` | `ai:trace:view` | 调用账本详情（含 `requestContent` / `responseContent`，可能为空） |
| POST | `/ai/observability/usage-stat/page` | `ai:trace:view` | 用量日统计分页（`yy_ai_usage_stats`，日期、用户、场景筛选） |
| POST | `/ai/observability/conversation/page` | `ai:trace:view` | 会话追踪分页（含已删除会话，按标题 / 用户 / 状态 / 创建时间筛选） |
| GET | `/ai/observability/conversation/detail?id=` | `ai:trace:view` | 会话追踪详情：按 `conversation → turn` 聚合用户/助手消息（含思考内容）、检索规划与检索快照、工具调用、本轮每次模型调用账本 |

> **排查示例**　遇到政策回答缺少依据，可先查看该轮是否触发检索、查询如何改写，再对照候选与入选片段，最后查看回答和引用。当前页面提供只读证据，自动评分与回归报告属于 AI-13。

---

## 六、多模型配置（库表与操作）

### 6.1 两种配置形态，别混

| | 本项目（现行） | Spring AI 官方 |
| --- | --- | --- |
| 配置位置 | DB 三张表（提供商 / 场景路由 / 模型配置） | `application.yml` 的 `spring.ai.openai.*` |
| 自动装配 | 已用 `spring.ai.model.*=none` 全部关闭 | 自动建 `ChatModel` / `ChatClient.Builder` |
| 多实例 | 一个 `provider_code` 一行，运行时按 code 取 | 每个 starter 一个 Bean，多实例要手工建 |
| 改动生效 | CacheSync 广播（Redis Stream），不重启 | 改配置重启（或 Nacos 刷新） |

官方那套在**单 provider、启动时就有 key** 的场景更省事；本项目要的是「key 在库里、能启停、能按场景切、模型级摘要参数」，所以自己管。想了解官方 `spring.ai.*` 写法（本项目不用），见 [SpringAI官方装配笔记](./SpringAI官方装配笔记.md)。

### 6.2 数据模型

`yy_ai_provider_config`（一家接入厂商一行，只保存接入信息与密钥）

| 字段 | 说明 |
| --- | --- |
| `provider_code` | 业务内唯一标识，如 `dashscope` / `deepseek` / `openai` |
| `vendor` | 厂商标识（`AiVendor` 枚举：`DASHSCOPE` / `DEEPSEEK` / `SILICONFLOW` / `OPENAI` / `CUSTOM`），创建后不可修改；决定默认接口地址与思考内容提取策略 |
| `vendor_params` | 厂商级参数（JSON 字符串，列 `VARCHAR(2048)`，由代码显式序列化）：`reasoningKey`、`reasoningMode`、`streamUsage`、`enableThinking` / `topK`、`extra` 等 |
| `sort_order` | 展示排序（升序，默认 0） |
| `base_url` | OpenAI 兼容端点 |
| `api_key_cipher` | 密文，`@EncryptedField(context="ai.provider.api_key")` |
| `enabled` | 启停；停用或未配置 key 的提供商不参与模型调用 |
| `timeout_ms` / `max_retries` | 请求超时默认 30000ms。`max_retries` 用于知识库入库时的批量向量化，流式问答重试见第五章第 4 节 |
| `health_status` / `last_check_time` | 最近一次连通性测试结论；改 `api_key` / `base_url` / `vendor_params` 时重置为 `UNKNOWN` 并清空检测时间 |
| `config_version` | 每次变更 +1；版本没变不重建客户端 |

> 提供商表不再保存 `model`、`is_default`、`weight`、`input_price_per_1k`、`output_price_per_1k`；不再有“默认提供商”。

`yy_ai_scene_route`（一个业务场景一行，可空）

| 字段 | 说明 |
| --- | --- |
| `scene_code` | `DEFAULT` / `PRODUCT_DESC` / `PRODUCT_QA` / `KNOWLEDGE_PLAN`（见 `AiScene` 枚举） |
| `model_id` | 路由模型 ID，指向 `yy_ai_model_config.id`，必须是 CHAT 模型；自动模式下不可用时按排序取第一个可用 CHAT 模型 |
| `temperature` / `max_tokens` | 场景级参数覆盖；`temperature` 留空时请求不下发该参数（由模型默认决定） |
| `daily_quota` | 场景级日额度（预留，未接线） |

`yy_ai_model_config`（`provider_id + model_code` 唯一，逻辑删除；上下文窗口、摘要策略与单价按模型维护）

| 字段 | 说明 |
| --- | --- |
| `provider_id` / `model_code` / `display_name` | 所属提供商主键、模型编码、展示名（`provider_code` 由仓储加载时批量回填，不落库；H5 bootstrap 的 `models` 列表取自启用项且要求所属提供商可用） |
| `sort_order` / `weight` | 展示排序（升序）与自动路由权重（0–100）；排序口径 `sort_order ASC → weight DESC → providerCode → modelCode`，未配置路由时用于选第一个启用 CHAT 模型 |
| `vendor_params` | 模型级参数 JSON（列 `VARCHAR(2048)`），覆盖所属厂商的同名项，留空只用厂商级配置 |
| `model_type` | `CHAT`（默认，聊天 / 摘要模型）/ `EMBEDDING`（知识库向量模型）；创建后不可改 |
| `enabled` | 是否在 H5 可选；指定 `modelId` 时停用项直接拒绝；`EMBEDDING` 全局只允许启用一条 |
| `input_price_per_1k` / `output_price_per_1k` | 输入 / 输出单价（分 / 千 token）；`EMBEDDING` 使用输入单价作为向量单价，输出单价恒为 0 |
| `embedding_dimension` | 仅 `EMBEDDING`：维度固定 1024 |
| `context_window_tokens` | 该模型上下文窗口（用于校验摘要触发阈值等） |
| `context_messages` | 请求级兜底窗口（默认 20，0 不限；首条提问与摘要始终保留） |
| `max_model_calls_per_run` | 单次用户提问内最多模型迭代次数（默认 10；工具循环每多一轮工具多一次模型调用，不是会话轮数上限；小于 2 时本轮不启用商品工具，最后一次允许调用清空工具定义） |
| `summary_enabled` / `summary_trigger_tokens` / `summary_keep_messages` / `summary_chars_per_token` | 状态级摘要压缩参数（默认启用、默认阈值 `min(max(1024, context_window_tokens / 2), context_window_tokens - 1)`，32k 模型即 16000、1024 窗口即 1023；必须小于上下文窗口；保留 6 条按整轮对齐、中文 2 字符≈1 token） |
| `config_version` | 每次变更 +1，写后广播 `ai:config` 同时刷新 `ModelCatalog` |

**厂商策略（`AiVendor`）**：枚举里声明厂商标识、展示名、默认接口地址、默认思考字段与思考口径（`CUSTOM` 无内置策略）。`vendor_params` 由**单一大全类 `VendorParams`** 承载（`reasoningKey` / `reasoningMode` / `streamUsage` / `enableThinking` / `topK` / `extra`，字段注释标注适用厂商），所有厂商共用一套解析，不再按厂商选参数类；反序列化忽略未声明字段（未知 key 直接丢弃），字段类型不匹配才视为非法。运行时 `VendorParamsResolver` 先取厂商级 `vendor_params`、再用模型级非空字段覆盖，产出 `reasoningKey` / `reasoningMode` 写进 `ModelRequest` 上下文：`ReasoningContentExtractor` 按声明的字段取（message metadata → response metadata），取不到才回落到通用扫描；`AiChatClientRegistry` 按厂商级 `streamUsage`（默认 `true`）决定是否请求 `stream_options.include_usage`。当前 `AiTurnRecorder` 按 `reasoningMode` 消费思考增量（`CUMULATIVE` 取新增后缀 / `DELTA` 直接追加，空或非法值回落前缀启发式）；`enableThinking` / `topK` / `extra` 与模型级 `streamUsage` 尚未接入实际请求参数（见待办清单）。所有厂商都走 OpenAI Chat Completions 协议，差异只在参数与字段，所以新增厂商不必改客户端代码。删除厂商时若仍有子模型，直接报 `AI_PROVIDER_HAS_MODELS`。

### 6.3 配置操作（页面优先，SQL 兜底）

**首选：管理端页面**「平台运营 → AI 模型配置」：

1. 在「提供商」页签新增：先选**厂商**（决定默认接口地址与思考提取策略，创建后不可改），再填编码 / 名称 / `base_url` / 明文 key；可按需勾选「快捷加模型」把该厂商的预置模型一并建好；「配置厂商参数」用结构化弹窗维护思考字段、思考口径、流式 usage、百炼的 `enableThinking` / `topK` 与 `extra` 键值对，保存即加密落库、自动广播、自动写操作日志；
2. 点「测试」确认连通（使用该提供商下第一个启用的 CHAT 模型，健康状态写回列表；失败原因看服务端日志）；
3. 「模型配置」页签维护每个模型的上下文窗口、摘要参数与输入/输出单价（EMBEDDING 填向量单价）；摘要触发阈值在未手动修改时默认跟随上下文窗口的一半自动推导（32k → 16000，1024 → 1023，且始终小于上下文窗口）；「配置模型级覆盖」复用同一参数弹窗，只保存需要覆盖的项，留空字段继承厂商级参数，不会把厂商参数复制进模型行；
4. 在「场景路由」页签按场景选择 CHAT 模型及参数覆盖。场景路由可留空，自动选模顺序见 6.4。

页面看不到明文 key（只回 `sk-****abcd`），编辑时留空 = 不改密钥。

**兜底：直接写库**（无页面环境 / 批量导入）。密钥必须先用应用同一套加密生成密文：

```java
// 一次性：在能拿到 Spring 容器的环境里执行，或临时写个 CommandLineRunner
String cipher = fieldCryptoService.encrypt("sk-xxxx", "ai.provider.api_key", false);
```

```sql
-- 1) 提供商只插入接入信息
INSERT INTO yy_ai_provider_config
  (provider_code, vendor, vendor_params, display_name, base_url, api_key_cipher,
   enabled, sort_order, timeout_ms, max_retries, config_version,
   create_time, update_time, create_by, update_by, delete_time)
VALUES
  ('dashscope', 'DASHSCOPE', '{}', '通义千问', 'https://dashscope.aliyuncs.com/compatible-mode/v1',
   '<上一步的密文>', 1, 0, 30000, 2, 1, NOW(), NOW(), 0, 0, 0);

-- 2) 具体模型（单价与策略都在模型行；一个提供商可有多行）
INSERT INTO yy_ai_model_config
  (model_type, provider_id, model_code, display_name, enabled, sort_order, weight,
   input_price_per_1k, output_price_per_1k, config_version,
   create_time, update_time, create_by, update_by, delete_time)
VALUES
  ('CHAT', <provider_id>, 'qwen-plus', '通义千问 Plus', 1, 0, 100, 80, 200, 1,
   NOW(), NOW(), 0, 0, 0);
```

手写 SQL 后要通知所有实例刷新——走框架缓存同步组件（底层 Redis Stream，有消费者组与 ACK/重试）：

```java
cacheSyncPublisher.publishCacheClean("ai", "config", "ai:config");
```

本地没有管理端时，直接往 Stream 写一条同样字段的消息即可（字段名见 `docs/框架组件/缓存同步.md`）：

```bash
TS=$(date +%s%3N)   # 毫秒时间戳；Windows 下自己填一个
redis-cli XADD cache:sync:stream "$TS-0" __type ai __subType config __cacheKey ai:config __timestamp "$TS"
```

日志里应立刻出现「收到缓存同步消息 [ai:config]」+「AI 提供商注册表已刷新」。注意 `youyu.cache-sync.enabled` 必须为 `true`（dev / prod 已开），否则消费者不启动、消息只会躺在 Stream 里。

> 改 key、改模型、改路由都是同一套：写库 → `config_version + 1` → 发一条 CacheSync 消息。`base_url` 必须显式给，否则会拿这家厂商的 key 去请求默认地址。

### 6.4 模型选择规则（无默认厂商 / 无默认模型）

系统不再维护“默认提供商”或“默认模型”，统一由 `ModelSelectionService` 解析：

1. **显式指定模型（H5 传 `modelId`）**：必须是存在、启用且为 `CHAT` 的模型，其所属提供商必须启用且有可用 key；任一不满足直接报错，不切换到其他模型（用户可换模型后重试）。
2. **自动模式（未传 `modelId`）**：先读场景自己的路由，没有则读 `DEFAULT` 路由；路由指定的模型启用且提供商可用则使用它，不可用则记 warn 并回落第 3 条（当前为最简单的 select + 排序策略）。
3. **路由未命中或路由模型不可用**：按 `sort_order ASC → weight DESC → providerCode → modelCode` 取第一个“启用 CHAT 模型 + 提供商可用”的模型；不可用的提供商会跳过，继续尝试下一个。
4. 没有任何可用模型时报 `AI_MODEL_NOT_CONFIGURED`，不猜、不回退到其他提供商。

可用 = `enabled=1` **且** `api_key_cipher` 解密后非空。表空或全不可用时，接口返回 `400001` 的模型未配置文案。

### 6.5 按场景用不同模型 & 按模型配上下文

**场景路由**：一个场景最多一条；删掉路由即回到 `DEFAULT`，连 `DEFAULT` 也没有时用排序第一的启用 CHAT 模型。SQL 兜底写法（`<model_id>` 为 `yy_ai_model_config.id`）：

```sql
-- 全局默认：便宜的模型
INSERT INTO yy_ai_scene_route
  (scene_code, model_id, config_version, create_time, update_time, create_by, update_by, delete_time)
VALUES
  ('DEFAULT', <便宜模型ID>, 1, NOW(), NOW(), 0, 0, 0);

-- 商品文案：换成更强的模型，并压低温度
INSERT INTO yy_ai_scene_route
  (scene_code, model_id, temperature, max_tokens, config_version, create_time, update_time, create_by, update_by, delete_time)
VALUES
  ('PRODUCT_DESC', <强模型ID>, 0.30, 800, 1, NOW(), NOW(), 0, 0, 0);
```

**按模型配上下文与摘要**：在「AI 模型配置 → 模型配置」页签按 `provider_id + model_code` 维护上下文窗口、摘要参数与单价（见 6.2 `yy_ai_model_config`）。H5 未指定 `modelId` 时走场景路由或排序第一的启用模型；指定 `modelId` 时直接按该模型配置的提供商 / 模型 / 策略执行（模型停用或提供商不可用直接拒绝，不回落路由）。

### 6.6 常见错误码

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| `400001 尚未配置可用的 AI 聊天模型…` | 没有启用 CHAT 模型，或所属提供商都不可用 | 页面新增/启用 CHAT 模型并确认提供商启用且配置了 key |
| `400001 所选模型不存在或已停用` | 指定 `modelId` 无效、是 EMBEDDING、已停用，或其提供商不可用 | 检查 bootstrap 返回的 `models` 与模型 `enabled` / 提供商状态 |
| `400001 AI 提供商 [xxx] 不可用或已停用` | 路由或模型所属提供商停用/无 key | 检查 `provider_code` 与 `enabled`、密钥 |
| `400001 该提供商下仍配置有模型，请先删除模型配置` | 删除仍有模型配置的 provider | 先删该提供商下的模型配置 |
| `400001 该模型正被场景路由引用，不能删除` | 删除被场景路由引用的模型 | 先改/删对应场景路由 |
| `400001 场景路由引用的模型不存在或不是对话模型` | 路由 `modelId` 指向不存在或 EMBEDDING 模型 | 选择存在且为 CHAT 的模型 |
| `400001 该轮回答无法重试，请重新提问` | `retryTurnId` 不属于当前用户/会话，或不是会话最后一轮，或不是可重试的 `FAIL` 状态（成功、`PARTIAL`、`SAVE_FAILED` 或已有工具调用） | 仅对会话最后一轮且首段输出前失败的轮次重试 |
| `400001 该轮已重试 5 次，请切换模型或重新提问` | 同一轮 `retry_count` 已达 5 次 | 让用户重新提问，或切换模型后重新发送 |
| `连通性测试失败，请查看服务端日志` | 该提供商下没有启用的 CHAT 模型、base_url 不通、key 错或模型名不存在 | 先配置启用 CHAT 模型；原始异常查服务端日志后改配置 |
| `AI 模型配置不存在或已删除` | 编辑/删除的 `modelId` 无效 | 刷新页面重新选择 |
| `当前会话正在处理中，请稍后再试` | 同会话已有在途生成 / 删除 | 等上一轮结束或换会话 |
| 密文解密失败 / 启动报 crypto 相关错误 | 主密钥换了 | 页面上重填一遍密钥（用当前主密钥重新加密） |

## 七、启动与运行

### 7.1 前置条件

- [ ] **JDK 25**、**Maven 3.6+**
- [ ] **PostgreSQL**（5432，库 `youyu_db`，需 pgvector 和支持 `pdb.jieba` 的 pg_search 扩展）
- [ ] **Redis**（6379，缓存同步 / 分布式锁）
- [ ] **Nacos**（可选；dev 不依赖，prod 用于注册与配置）
- [ ] **API Key**（通义千问 / OpenAI / 任意 OpenAI 兼容厂商）——**没有也能启动**，AI 接口返回「未配置」

### 7.2 初始化数据库

AI 表与业务表同库（`youyu_db`），脚本只建表、不建库、不 seed 数据：

```bash
psql -h 127.0.0.1 -p 5432 -U postgres -d youyu_db -v ON_ERROR_STOP=1 -f youyu-ai/sql/init-ai.sql
```

在 psql 执行 `\dt yy_ai*`，核对初始化脚本创建的 11 张表。

| 用途 | 表名 |
| --- | --- |
| 提供商、模型与场景路由 | `yy_ai_provider_config`、`yy_ai_model_config`、`yy_ai_scene_route` |
| 调用账本与用量统计 | `yy_ai_call_record`、`yy_ai_usage_stats` |
| 会话、轮次、消息与工具调用 | `yy_ai_conversation`、`yy_ai_turn`、`yy_ai_message`、`yy_ai_tool_call` |
| 知识库资料与切片 | `yy_ai_knowledge_doc`、`yy_ai_knowledge_chunk` |

AI 服务启动时，SAA `PostgresSaver` 另行创建检查点表 `graphthread` 和 `graphcheckpoint`（`createTables=true`）。

### 7.3 环境变量

只有主密钥是必须的（prod 下为空会直接启动失败），其余走 `application-dev.yml` 默认值：

```bash
# Linux / macOS
export YOUYU_CRYPTO_MASTER_KEY=your-local-master-key
export SPRING_PROFILES_ACTIVE=dev

# Windows PowerShell
$env:YOUYU_CRYPTO_MASTER_KEY="your-local-master-key"
$env:SPRING_PROFILES_ACTIVE="dev"
```

> dev profile 已有兜底值（`youyu-local-dev-crypto-key-change-me`），本机跑可以完全不设；一旦换过主密钥，已落库的密文就解不开了，只能重配 key。

### 7.4 编译与启动

```bash
# 首次或改了公共模块：全量安装一次（约 2-5 分钟，首次要下依赖）
mvn clean install -DskipTests

# 开发环境推荐直接跑
mvn spring-boot:run -pl youyu-ai/youyu-ai-bootstrap

# 或打包后运行
mvn -pl youyu-ai/youyu-ai-bootstrap -am package -DskipTests
java -jar youyu-ai/youyu-ai-bootstrap/target/youyu-ai-bootstrap-0.0.1-SNAPSHOT.jar
```

**只改 AI 模块时**不需要每次全量 install，跑 `mvn -pl youyu-ai/youyu-ai-api,youyu-ai/youyu-ai-impl test` 即可（公共模块/框架改动才全量）。

### 7.5 验证

- 健康检查：`curl http://localhost:9010/actuator/health`
- API 文档（dev）：`http://localhost:9010/doc.html` / `/swagger-ui/index.html`
- 先用管理端配好提供商与至少一个启用 CHAT 模型（新增时可勾选预置模型，再点「测试」看连通性），再调接口。网关视角路径是 `/api/ai/...`；**直连 9010 时 Controller 挂在 `/text`、`/provider`、`/conversation` 等，要自己补身份头与 `YY-Digest: sha-256=:BASE64(原始 body):`**（缺 digest 会被挡成 400 `digest.required`）：

```bash
curl -X POST http://localhost:9010/text/polish \
  -H "Content-Type: application/json" \
  -H "YY-User-Id: 1" \
  -H "YY-User-Type: STAFF" \
  -H "YY-Digest: sha-256=:..." \
  -d '{"originalText":"这个产品很好用","style":"marketing","targetLanguage":"zh"}'
```

### 7.6 生产部署

- Nacos 中创建 Data ID `ai-service.yaml`（Group `DEFAULT_GROUP`），内容参考 `nacos-config/ai-service.yaml`（缓存同步开关、日志级别；provider 配置仍走库，不在 YAML）；
- 设置环境变量 `YOUYU_CRYPTO_MASTER_KEY`（必须）、`SPRING_PROFILES_ACTIVE=prod`、JVM 参数（如 `-Xms2g -Xmx4g -XX:+UseZGC`）；
- 健康检查 `GET /actuator/health`；生产已关闭 springdoc / knife4j。

### 7.7 常见问题排查

| 问题 | 排查 |
| --- | --- |
| dev 启动报 Nacos 连接失败 | dev 的 `application-dev.yml` 已关闭 Nacos 配置与注册；若仍连说明 profile 不是 dev，检查 `SPRING_PROFILES_ACTIVE` |
| `Invalid API key` / 调用失败 | 管理端点「测试」；查服务端日志里的原始异常；SQL `SELECT p.provider_code, p.enabled, p.config_version, p.health_status, m.model_code, m.enabled AS model_enabled FROM yy_ai_provider_config p LEFT JOIN yy_ai_model_config m ON m.provider_id = p.id AND m.delete_time = 0 WHERE p.delete_time = 0` 确认提供商启用、key 非空且是用**当前**主密钥加密的、存在启用的 CHAT 模型；手写 SQL 记得发 CacheSync 消息 |
| 改了配置但调用没变 | 确认 `youyu.cache-sync.enabled=true`，看日志有没有「收到缓存同步消息 [ai:config]」；或直接发一条 XADD 刷新 |
| 端口 9010 被占用 | `netstat -ano | findstr :9010`（Windows） / `lsof -i :9010`；或改 `server.port` |
| 依赖解析失败 | `mvn clean` 后重新 `mvn clean install -DskipTests -U`，检查网络（首次要下 Spring AI 依赖） |
| 数据库连接失败 | 确认 PostgreSQL 已启动、`youyu_db` 存在且有 AI 表；检查 `application-dev.yml` 数据源 |
| 日志在哪 | 默认输出到控制台；`nohup` / 重定向启动时看对应文件（如 `ai-service.log`）。dev 可在 `application-dev.yml` 调 `logging.level.com.youyu.ai=DEBUG` |

## 八、调用方怎么接

**前端（管理端 / 商城 H5）**：直接打网关，带登录态与网关签名头（`YY-UserId` / `YY-Digest` 等由前端请求拦截器统一加），不经任何后端服务转发。

```javascript
// 文本润色
const resp = await request.post('/api/ai/text/polish', {
  originalText: '这个产品很好用',
  style: 'marketing',
  targetLanguage: 'zh',
  maxLength: 500
})
const polished = resp.data.polishedText

// 文本生成
const gen = await request.post('/api/ai/text/generate', {
  prompt: '请为一款智能手表写一段产品介绍',
  topic: '智能穿戴设备',
  length: 'medium',
  temperature: 0.7
})
const generated = gen.data.generatedText
```

**后端服务**：当前仓库内没有服务需要调 AI。真要调，HTTP 打网关（或直连 9010 并补身份头 + `YY-Digest`）即可，不要新增内部 Feign 契约——`youyu-ai-api` / `youyu-ai-sdk` 仅作为预留骨架保留。接入示例见 [商品服务的 AI 集成示例](../商品服务/AI集成示例.md)。

## 九、配置生效机制、缓存与降级

### 1. 配置生效（不重启）

1. 管理端保存 → 写库（`api_key` 加密）→ `config_version + 1`。
2. 调 `CacheSyncPublisher.publishCacheClean("ai", "config", "ai:config")` 发缓存同步消息；框架 CacheSync（Redis Stream + 消费者组 + ACK/重试）投递到本服务，`ProviderCatalog`、`SceneRouteCatalog`、`ModelCatalog` 各自实现 `CacheCleanHandler` 失效 Caffeine 快照（下次访问回源）。
3. 取不到 publisher（dev 关掉 cache-sync）时，写后事务提交后直接调三个 catalog 的 `refresh()`，保证本地改完立刻生效。
4. 客户端由 `AiChatClientRegistry` 按 `provider_code + config_version` 惰性重建，版本没变复用同一连接池。

> 不存在自建 Redis 发布订阅或 60s 轮询兜底；CacheSync 可靠投递，丢消息不会静默丢配置。

### 2. 缓存

- **AI 回答不缓存**：同一个问题问两次就是两次调用、两次计费（AI 输出没有确定性复用的价值；润色结果也不应复用）。
- 缓存的是配置快照（Caffeine 懒加载，广播失效）与 ChatClient（最多 32 个、空闲 30 分钟过期；连通性测试复用同一缓存项）。

### 3. 重试（无模型降级）

AI 服务不可用时返回友好错误信息，不影响主业务流程，并记录错误日志便于排查。超时默认 30 秒。**单轮调用不做自动降级 / 切换备用模型**：首段输出前失败时适配器恢复 Agent 状态并抛出，轮次落 `FAIL`，由用户在 H5 点「重试」重发同一轮（`retryTurnId`）；自动模式重试时重新解析路由，手选模型由用户自行切换；每轮最多重试 5 次（`retry_count`）。吐字后中断落 `PARTIAL` 并保留半截回答，不支持重试；回答落库失败（`FAIL + SAVE_FAILED`）同样不可重试。提供商的 `max_retries` 不控制会话轮次重试。

## 十、注意事项与 FAQ

1. **API Key 安全**：API Key 只以密文落库（`@EncryptedField`），读接口只回掩码；主密钥经环境变量 `YOUYU_CRYPTO_MASTER_KEY` 注入，禁止与密文同库、禁止提交仓库。
2. **成本控制**：建议设置每日调用上限、单用户调用频率限制、预算告警通知（额度与频控为后续任务）；账本已按真实 token 记成本。
3. **内容合规**：AI 生成内容建议增加敏感词过滤与人工审核，保留调用日志便于追溯。
4. **错误处理**：AI 服务可能因网络或配额问题失败，业务方需做好降级处理。
5. **okhttp / okio 版本**：`spring-ai-openai` 传递 okhttp 4.12.1（okio 3.6.0），`opentelemetry-exporter-sender-okhttp` 传递 okhttp-jvm 5.3.2（要求 okio 3.16+），两者类名相同，不统一会抛 `NoSuchMethodError: Okio.socket`。根 pom 已把 `okio-jvm` 统一到 3.16.4（`${okio.version}`），升级 Spring AI 或 OTel 时别把这个覆盖删掉。

### Q1: 缓存会影响实时性吗？

- AI 回答不缓存；缓存的是配置快照（CacheSync 广播后失效）与 ChatClient（按 `provider_code + config_version` 复用）。
- 改完配置保存即广播刷新，不用重启；看不到变化先查 `youyu.cache-sync.enabled=true` 与同步日志。

### Q2: 如何处理 AI 服务超时？

- 已设置合理的超时时间（默认 30 秒，`timeout_ms` 可按 provider 配置）；
- 失败时返回友好错误信息；
- `max_retries` 控制知识库入库时的批量向量化重试。商城会话符合条件时由用户重试原轮次，详见第五章第 4 节。

### Q3: 用量与成本怎么记？

- Token 取模型返回的真实 usage（`ChatResponse.getMetadata().getUsage()`），模型不返回时记 0，不估算；
- 成本按 实际执行模型配置的单价计算，落 `cost_micros`（整数微元，1 微元 = 1e-6 元），单价单位是「分 / 千 token」；
- `yy_ai_call_record`（每次调用明细，含 `conversation_id` / `turn_id` / 场景 / 模型 / `call_type` / token / 成本 / 状态 / 耗时 / `trace_id`）、`yy_ai_usage_stats`（按 `user_id + scene_code + stat_date` 聚合，重算今天 + 昨天、先删后插幂等）；
- 记账失败只打 error 日志，不影响本次调用；调用正文默认不落库。

## 十一、后续规划

统一维护在 [AI 模块规划](./AI模块规划.md)（产品功能全景 + 任务编号 / 验收标准 / 优先级 / 明确不做），本文不复述。

## 相关文档

- [模块结构.md](./模块结构.md) - 目录树、DDD 分层、ReactAgent 与摘要压缩实现细节
- [AI 模块规划](./AI模块规划.md) - 产品功能全景、工程任务与路线图
- [RAG与知识库设计](./RAG与知识库设计.md) - 平台政策知识库、向量库选型与实施步骤（Phase B 定稿设计）
- [知识库阶段一验收记录](./知识库阶段一验收记录.md) - 阶段一自动化测试覆盖与待真实环境逐条复核的 1–11 条验收清单
- [技术选型.md](./技术选型.md) - 版本矩阵、选型理由与验证结论
- [SpringAI官方装配笔记](./SpringAI官方装配笔记.md) - 官方 `spring.ai.*` 多 provider 语义（仅供对照）
- [商品服务 AI 集成示例](../商品服务/AI集成示例.md) - 前端直调示例
- [Spring AI 官方文档](https://spring.io/projects/spring-ai) · [阿里云通义千问文档](https://help.aliyun.com/zh/dashscope/) · [OpenAI API 文档](https://platform.openai.com/docs)
