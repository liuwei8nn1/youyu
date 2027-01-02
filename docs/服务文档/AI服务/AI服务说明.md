# AI 服务说明

> **本文定位**：AI 服务的现状主说明书——接口清单、SSE 协议、配置项、模型选择、库表与运行排错。
> 包结构与 ReactAgent 内部实现见 [模块结构](./模块结构.md)；版本与选型理由见 [技术选型](./技术选型.md)；RAG 算法细节见 [RAG与知识库设计](./RAG与知识库设计.md)；评测操作与基线见 [知识库评测与回归](./知识库评测与回归.md)；后续任务见 [AI模块规划](./AI模块规划.md)。

## 一、服务概述

YouYu AI Service 是一个独立的 AI 能力微服务，基于 Spring AI 框架实现，支持多种 AI 提供商（阿里云通义千问、OpenAI、硅基流动等）。

服务分两条独立用例线，不要混着写：

| 用例线 | 场景 | 入口 | 有没有历史/上下文 | 是否需要工具 |
| --- | --- | --- | --- | --- |
| 一次性文本 | 润色、生成 | `/text/polish`、`/text/generate` | 没有，一次一问一答 | 不需要 |
| 会话 | C 端流式问答 | `/conversation/chat/stream` | 有，同一会话复用 Agent 状态（状态级摘要压缩 + 模型级请求窗口，默认最近 20 条） | 已注册只读商品事实工具 `getProductFacts`；订单摘要仅 `ORDER` 意图受控注入系统提示 |

一次性文本是 `ChatClient.prompt().user(...).call()`，纯函数式；会话交给 Spring AI Alibaba 的 `ReactAgent`（`ReactAgentConversationAdapter` 装配，应用层只依赖 `ConversationAgent` 端口），上下文与执行现场在 Agent 状态（saver 检查点）里，系统提示、商品锚点与窗口裁剪在请求级拦截器完成。两条线都只走 `AiChatClientRegistry` 拿 ChatClient（同一家厂商同一配置版本复用同一个客户端）。

**当前能力**　商城「AI 助理」已接入知识库检索（1:N 知识库与 ACL 可见性）、商品事实只读工具（`getProductFacts`）与订单摘要受控注入；H5 实时与历史均展示参考来源，管理端「平台运营 → AI 运行观测 → 会话追踪」可按轮核对检索规划、候选 / 入选片段、工具调用和模型账本。评测与回归已落地为后台正式功能（「知识库 → 评测与回归」，详见 [知识库评测与回归](./知识库评测与回归.md)）。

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

业务规则集中在校验层与应用服务里：编码唯一、被模型或路由引用不可删；场景路由只引用 CHAT 模型；CHAT 可同时启用多个（按路由选用），EMBEDDING 全局只允许启用一条——启用第二条冲突报错 `ai.embedding.multiple.enabled`（`AI_EMBEDDING_MULTIPLE_ENABLED`），不自动停用旧模型，写入口在 Redisson 锁 `ai:model:embedding:enabled`（等锁 3s）内校验，换向量模型需先停用旧模型再启用新模型；字段长度按表列宽校验；温度 0–1、`maxTokens` 1–8192、单价 0–1000000、超时 1000–300000ms、批量向量化重试 0–5 次。请求 DTO 全部 `@CheckForm` + `implements Form`，文案走 `AiI18nKey`（中英两份）。每个管理端方法显式 `@Permission(value = ..., userType = UserType.STAFF)`——方法级注解一旦存在类级不参与，只写 value 会丢掉员工身份校验。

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
- **执行**：`ReactAgentConversationAdapter` 内部装配 Spring AI Alibaba `ReactAgent`（拦截器链路与分工见 [模块结构](./模块结构.md) §四）：
  - **商品工具与结果分类**：只注册只读工具 `getProductFacts`（`ProductFactsTool`：商品 ID 只从请求上下文 metadata 读取，不经过模型入参；出参只含名称 / 卖点描述截断 300 字 / 是否上架 / 是否有货）。结果分三类：① 查到 → 白名单字段文本（成功）；② 商品不存在 / 已删除 / 未上架（商品服务业务码 `404001` `RESOURCE_NOT_FOUND` 或 `409003` `STATE_NOT_ALLOWED`）→ 正常「未查到在架商品」引导文案（账本 / SSE 记成功）；③ 其他业务错误码、空响应、Feign 超时或异常 → 固定「暂时无法查询商品」引导文案，通过同线程提示让工具记录记为 `FAIL` 或 `TIMEOUT`（不记成功）。可用 `youyu.ai.tool.product-facts.enabled=false` 关闭（系统提示同步改为「没有可用的商品查询工具」）。商品 Feign 单独配置短超时（连接 1s / 读取 2s）。
  - **工具暴露与预算**：满足全部条件才把商品工具定义放进模型请求——开关开启、`maxModelCallsPerRun >= 2`、当前轮有 `productId`、工具预算未耗尽、本次不是最后一次允许的模型调用。预算与 SAA `checkToolCallLimits` 同口径：从当前轮最后一个 `UserMessage` 之后统计所有 `ToolResponseMessage`（含未注册工具或超限被框架拒绝产生的工具响应）；`max-calls-per-tool` / `max-total-calls-per-turn` 配 `-1` 表示该维度不限，`0` 表示立即视为耗尽。`ModelCallLimitHook` 与框架 `toolCallLimits` 保留兜底。
  - **入参校验与结果脱敏**：白名单无参工具只接受空参数（null / 空串 / JSON null / 空对象 / 全空值）并归一为 `{}` 执行；非法 JSON、数组或非空对象直接返回固定 `[工具参数无效]`，不进入框架参数绑定也不调用下游。框架 `ToolExecutionExceptionProcessor` 只返回固定占位；`isError()` 响应、未登记工具结果、异常文本与超时详情一律落 `[工具执行失败]` / `[工具执行超时]` 占位，不把原文交给模型、检查点或 SSE。
  - **检查点与历史脱敏**：`SanitizingCheckpointSaver` 装饰 `BaseCheckpointSaver`（幂等包装），每次 `put()` 清理待保存状态副本中的白名单无参工具入参为 `{}`（不改正在执行的图状态；删除会话先解包校验底层为 `PostgresSaver` 再删 `graphthread`）；`ToolCallHistorySanitizerHook` 在模型调用前清理历史工具入参；`ConversationToolHistoryFilter` 过滤已完成轮次的商品工具调用与响应（商品上下文只对当前消息生效，当前轮工具链完整保留）。
  - **超时与工具收尾**：Agent 外层输出流超时 = 提供商 `timeout_ms` + `max(0, max-total-calls-per-turn)` × `outer-timeout-allowance-ms`（模型请求自身仍按 `timeout_ms` 超时）。外层超时 / 异常退出时对已开始未完成的工具按 `TIMEOUT` 收尾并补发一次 `tool_result`，随后关闭采集器忽略迟到回调。工具登记顺序为先推 SSE `tool_call`、再登记到活动工具表（同一锁内），避免已结束工具在取消收尾时被误标超时。
  - **窗口与检查点**：窗口裁剪以最后一个用户提问为界，整段保留当前提问 + 工具调用链（不拆配对），摘要压缩不越过当前轮提问；每轮只保留最近 `youyu.ai.conversation.checkpoints-retained`（默认 1）条检查点。
  - **失败现场**：首段输出前失败恢复 Agent 状态至本轮调用前，轮次落 `FAIL`；吐字后中断抛 `AiStreamAbortedException`（带半截回答与 `ChatRunMeta` 现场：实际提供商 / 模型 / 单价 / usage）落 `PARTIAL` 不可重试，并把「本轮提问 + 半截回答」补进 Agent 状态；已执行工具调用后模型再失败按 `PARTIAL` 保留工具记录。单轮不做模型降级。
  - **事务边界**：重试与普通新轮次都在状态切换（`tryIncrementRetry` / `insertRunning`）前完成所有只读查询；普通新轮次的 `insertRunning` 与用户消息保存在同一短事务内，提交后才发送 `meta` 事件（事务内不含检索、模型调用或 Feign 请求）。助手消息保存失败时轮次落 `FAIL(SAVE_FAILED)`。
- **轮次重试**：H5 仅在最后一条助手消息报错、已获得轮次 ID 且无正文、思考及工具调用时提供重试入口，主动停止除外。请求带 `retryTurnId` 时复用原轮次与原用户消息（不新建轮次、不重复保存用户消息）：校验该轮属于当前用户与会话、是该会话最后一轮、状态为 `FAIL` 且不是 `SAVE_FAILED`、没有任何工具调用记录，成功后切 `RUNNING`、清空错误码、写入本次 `trace_id` 并 `retry_count + 1`，单轮最多 5 次，超限报 `AI_RETRY_LIMIT_EXCEEDED`。重试时每次请求都重新解析目标模型：自动模式重算路由（场景路由模型此时可用则用，否则按排序取第一个可用模型），手选模型则使用当前请求的 `modelId`（用户可在 H5 自行切换后再重试）。
- **同会话互斥**：同一会话已有回答在生成时，再发消息返回 `AI_CONVERSATION_BUSY`（删除会话同理）；多实例用 `RedisUtil.attemptInWatchdogLock` 按会话加锁（watchdog 自动续期），锁覆盖整个流式执行 / 删除提交之后。会话**不限制轮数**，`turn_count` 仅做展示计数，长会话上下文交给摘要压缩。
- **账本与轮次结算**：每次实际模型调用各记一条账本（`call_type=chat`，摘要调用 `call_type=summary`），保留各自的真实 usage 与成功 / 失败状态，不用首条记录覆盖整轮。轮次开流前落 `RUNNING` → 正常完成 `SUCCESS` / 输出或工具执行后中断 `PARTIAL` / 未产生输出失败或取消 `FAIL`。
- **取消与断流**：客户端停止生成 / 断开 SSE，或 `SseEmitter.send()` 抛 `IOException`（Controller 捕获后只置 `cancelled=true` 不抛出）时，`AiChatApplicationService.timedOnEvent` 在每次回调推送前与推送后各检查一次取消标记，发现取消立即抛 `AiStreamCancelledException` 中止后续模型与工具执行（不会在发送失败后继续调商品工具）。取消若发生在已有模型调用或摘要调用之后，适配器把取消包装为带用量现场的 `AiStreamFailedException`（cause 保留取消原因）上抛，结算已产生的真实 token 与成本，不按零用量丢账；若已有半截回答 / 已执行工具，按现场落 `PARTIAL` 或保留已有记录收尾。轮次状态与 assistant 消息同事务保存。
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
| `youyu.ai.tool.max-calls-per-tool` | `2` | 单轮提问内同一工具最多被调用次数（含框架拒绝产生的工具响应计数）；`-1` 表示不限，`0` 表示不暴露该工具 |
| `youyu.ai.tool.max-total-calls-per-turn` | `4` | 单轮提问内所有工具调用总次数上限（同口径）；`-1` 表示不限（此时不额外累加外层等待预算），`0` 表示不暴露工具 |
| `youyu.ai.tool.outer-timeout-allowance-ms` | `3000` | 每个工具调用预留给 Agent 外层输出流超时的等待预算（外层超时 = 提供商 `timeout_ms` + 单轮工具总上限 × 该值；模型请求自身仍按 `timeout_ms` 超时） |
| `youyu.ai.call-log.content-max-length` | `2000` | 账本正文截断长度 |
| `youyu.ai.usage.rebuild-initial-delay-ms` | `60000` | 用量日聚合首跑延迟 |
| `youyu.ai.usage.rebuild-interval-ms` | `300000` | 用量日聚合间隔（重算今天 + 昨天，先删后插） |

> 用量日聚合**不是接口**，是 `interfaces/task/AiUsageStatsTask` 里的 `@Scheduled`；上生产把 `@EnableScheduling` 关掉、换成 xxl-job 触发 `AiUsageStatsApplicationService#rebuildRecent()` 即可。上下文与摘要参数已改为**模型级配置**（`yy_ai_model_config`），见下一节。

### 5. 知识库管理（管理端）

网关 `/api/ai/knowledge/**` → `ai-service`（`StripPrefix=2`），Controller 映射 `/knowledge/**`；管理端页面「平台运营 → 知识库」（`youyu-admin/src/views/platform/knowledge/index.vue`）。仅员工（方法级 `@Permission(..., userType = UserType.STAFF)`），权限码 `ai:knowledge:{view,create,update,delete}`（检索调试复用 `ai:knowledge:view`，评测查看复用 `ai:knowledge:view`、发起评测用 `ai:evaluation:run`）。

**知识库容器（`/ai/knowledge/base/**` → `AiKnowledgeBaseController`）**：知识库与资料为 1:N，资料归属一个知识库，同库内内容指纹唯一、不同库可重复。

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| GET | `/ai/knowledge/base/list` | `ai:knowledge:view` | 知识库列表（含 `visibility` / `ownerId` / 授权用户 / 资料数） |
| POST | `/ai/knowledge/base/create` | `ai:knowledge:create` | body `{ name, description?, visibility?, userIds? }`；`visibility` 为 `PUBLIC`（默认，所有用户可检索）或 `RESTRICTED`（仅 owner 与 `userIds` 授权用户可检索），创建人为 owner |
| POST | `/ai/knowledge/base/update` | `ai:knowledge:update` | body `{ id, name, description?, visibility, userIds? }`；全量更新名称 / 说明 / 可见性 / 授权用户；切回 `PUBLIC` 清空授权表 |
| POST | `/ai/knowledge/base/delete?id=` | `ai:knowledge:delete` | 仅空库（无未删除资料）允许删除；逻辑删知识库并清理授权 |

可见性规则：`RESTRICTED` 的 `owner` 不写授权表；普通用户 RAG 检索前解析「`PUBLIC` 或 `owner_id=userId` 或授权表存在记录」的知识库 ID 集合，检索 SQL 加 `kb_id` 范围过滤，无可访问库直接返回空结果（不触发 embedding 与检索 SQL）。规划提示只注入有权限库的元信息，不泄露无权库标题。

**资料与切片管理（`/ai/knowledge/**` → `AiKnowledgeController`）**

| 方法 | 路径 | 权限码 | 说明 |
| --- | --- | --- | --- |
| POST | `/ai/knowledge/upload` | `ai:knowledge:create` | 上传登记：先走文件服务 presign/put/confirm（`businessType=ai-policy`）拿 `fileId`，再调本接口；校验归属（`/internal/file/owned`）、扩展名（`txt / md`）、大小（≤ 10MB）、非空、同知识库内 SHA-256 内容指纹去重（部分唯一索引 `(kb_id, content_hash)` 兜底并发，冲突转业务错误 `ai.knowledge.duplicate`）；文档级切块参数可选 `targetChars`（50–2000，目标长度）/ `maxChars`（100–4000，上限）/ `overlapChars`（0–500，需小于目标长度）/ `minChars`（0–500，不大于目标长度），未传按默认值或按上限 80% 推导并**解析后快照落库**；TXT 另可选 `txtSeparator`（≤ 32 字，`\n / \t / \r` 转义）与 `maxTokens`（50–2000，按 1 token≈2 字符换算成上限与目标，与 `targetChars / maxChars` 互斥），md 传这两项直接 400；扩展名白名单取 `DocumentNormalizerRegistry` 注册集合；落 `PENDING`，返回 `{ docId, status }` |
| GET | `/ai/knowledge/list` | `ai:knowledge:view` | 全部资料摘要（支持 `kbId` 过滤，按 `update_time DESC`），含 `kbId / kbName / status / errorCode / errorMessage / chunkCount / processedChunks / totalChunks / embeddingModel / stale`；`stale=true` 表示向量模型与当前启用的 EMBEDDING 模型不一致、待重新向量化 |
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

**检索核心（`KnowledgeRetriever`，调试台与商城问答共用）**

- **词项通道**：生产固定 BM25（ParadeDB `pg_search`；调试台可传 override 对比 TS_RANK；`search_vector` + GIN + `ts_rank_cd`），统一用数据库 `pdb.jieba` 分词；查询词元过滤标点与停用词（调优配置 `stopwords`）；只要求资料 `READY` 且未删除，**不按 `embedding_model` 过滤**（模型停用 / 切换后仍可词项召回）。
- **向量通道**：当前启用的 EMBEDDING 模型生成 query 向量（独立超时 `query-embed-timeout-ms` 默认 5s，不重试），pgvector `<=>` 精确扫描，只检索 `READY` 且 `embedding_model` 等于当前模型、距离 ≤ `vectorMaxDistance`（默认 0.35，可在 `yy_meta` 调整）的切片。
- **融合与裁剪**：Java 侧 RRF（常数 `60`）融合两路 → `fusionTopK`（默认 8）；`selectForContext` 按 RRF 顺序裁剪：单资料最多 `maxPerDoc`（默认 3）条、总预算 `maxContextChars`（默认 3000）字符，超预算切片跳过、不截断正文。
- **调优配置读表**：`KnowledgeRetriever` 通过 `MetaClient#getDefault(MetaType.AI_KNOWLEDGE_RETRIEVE)` 读取 `yy_meta` 平台默认层（`domain=ai`, `merchant_id=-1`），**单次检索只读一次**并复用给裁剪；未配置（MetaClient 返回 `null`，含远程不可达）时用 `KnowledgeRetrieveConfig` 代码默认值，反序列化 / 类型漂移等异常不吞、直接上抛。该类型标记为平台默认层专属（商户层 `create / update` 拒绝，仅 `/meta/default/save` 可写），修改后台「平台运营 → 默认配置」即时生效，不需要重启。
- **降级**：query embedding 未配置 / 提供商不可用 / 超时 / 向量 SQL 失败只记 warn 并降级为仅词项通道，返回原因码（`NO_EMBEDDING_MODEL / PROVIDER_UNAVAILABLE / QUERY_EMBED_FAILED / VECTOR_SEARCH_FAILED / LEXICAL_TOKENIZE_FAILED / LEXICAL_SEARCH_FAILED`）；词项通道失败同理标 `degraded`。
- **账本**：query embedding 记 `KNOWLEDGE_QUERY`（`call_type=embedding`），成功失败都落账；两个场景为知识库常量（`KnowledgeErrorCode`），不进 `AiScene` 枚举。

**库表与模型配置**

- `yy_ai_knowledge_base` / `yy_ai_knowledge_base_user`：知识库容器与 `RESTRICTED` 授权表；`yy_ai_knowledge_doc.kb_id` 指向所属知识库。
- `yy_ai_knowledge_doc`：资料主表（`kb_id / title / file_name / file_id / file_ext / file_size / content_hash / status / chunk_count / error_code / effective_at / embedding_model / raw_text / chunk_config_hash / reparse_requested / txt_separator / max_tokens / target_chars / max_chars / overlap_chars / min_chars / processed_chunks / total_chunks`），未删除资料按 `(kb_id, content_hash)` 部分唯一索引去重（同库重复上传拒绝，不同库可重复）。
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

#### 评测与回归入口（管理端）

后台评测接口挂在 `/ai/knowledge/evaluation/**`（`AiKnowledgeEvaluationController`）：`GET /suites`（内置用例集列表）、`POST /start`（发起评测，权限 `ai:evaluation:run`；范围支持单篇 `docId`、一个或多个 `kbIds` 或全部，模式支持检索层 / 规划后检索 / 完整问答）、`GET /runs` 与 `GET /detail`（运行列表与报表，权限 `ai:knowledge:view`）。任务记录落 `yy_ai_evaluation_run`，由 `AiKnowledgeEvaluationTask` 异步执行（默认并发 1，避免放大模型费用），单测不触发真实评测。用例格式、CLI 命令、评分口径与基线报告统一见 [知识库评测与回归](./知识库评测与回归.md)。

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

官方那套在**单 provider、启动时就有 key** 的场景更省事；本项目要的是「key 在库里、能启停、能按场景切、模型级摘要参数」，所以自己管。官方 `spring.ai.*` 多 provider 装配机制与弃用原因见 [技术选型](./技术选型.md) 第六节。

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

> 通用环境准备（Nacos / Redis / PostgreSQL / RocketMQ 安装与初始化）、多服务启动顺序与通用排错见 [部署与初始化](../../部署文档/部署与初始化.md) 和 [AGENTS-启动运维](../../agents/AGENTS-启动运维.md)，本节只列 AI 服务自身必需项。

### 7.1 前置与数据库初始化

- **运行环境**：JDK 25（必须）、Maven 3.6+；PostgreSQL（`youyu_db` 库，需 `pgvector` 与支持 `pdb.jieba` 的 ParadeDB `pg_search` 扩展）；Redis（CacheSync 配置广播、会话互斥锁、EMBEDDING 启用锁）。Nacos 在 dev 默认关闭、prod 启用。
- **API Key**：没有 Key 也能正常启动——AI 接口返回「尚未配置可用的 AI 聊天模型」（`400001`），`bootstrap.available=false`，不伪造回答。
- **初始化脚本**：AI 表与业务表同库 `youyu_db`，脚本只建表、不建库、不 seed 配置数据：

```bash
psql -h 127.0.0.1 -p 5432 -U postgres -d youyu_db -v ON_ERROR_STOP=1 -f youyu-ai/sql/init-ai.sql
```

执行后 `\dt yy_ai*` 应有 **14 张表**：

| 分组 | 表名 | 关键说明 |
| --- | --- | --- |
| 配置（3） | `yy_ai_provider_config`、`yy_ai_model_config`、`yy_ai_scene_route` | 厂商接入与密文 key / 模型单价与上下文策略、`model_type` / 场景 `model_id` 路由与温度覆盖 |
| 账本与统计（2） | `yy_ai_call_record`、`yy_ai_usage_stats` | 每次模型 / 向量调用明细（含 `conversation_id` / `turn_id` / `call_type`）/ 日聚合 |
| 会话链路（4） | `yy_ai_conversation`、`yy_ai_turn`、`yy_ai_message`、`yy_ai_tool_call` | 通过 `turn_id` 与 `conversation_id` 关联：`yy_ai_turn` 存轮次状态、`intent` / 检索快照与 `context_snapshot`（JSONB：`productId` + `kbIds`）；`yy_ai_message` 存 `turn_id`、正文、`reasoning_content`、`sources`（**无 `product_id` 列**，接口从快照回填）；`yy_ai_tool_call` 存工具明细，`status`（0 失败 / 1 成功 / 2 超时），唯一键 `(turn_id, call_index)` |
| 知识库与评测（5） | `yy_ai_knowledge_base`、`yy_ai_knowledge_base_user`、`yy_ai_knowledge_doc`、`yy_ai_knowledge_chunk`、`yy_ai_evaluation_run` | 知识库容器与授权 / 资料（`kb_id`、状态机、`raw_text`）/ 切片（`search_vector` tsvector、`embedding vector(1024)`）/ 评测运行与报表 |

此外 SAA `PostgresSaver` 启动时自建检查点表 `graphthread` 与 `graphcheckpoint`（小写，`createTables=true`）。完整字段与索引以 `youyu-ai/sql/init-ai.sql` 为准，本节只列关联定位。

### 7.2 环境变量与本地启动

密钥加解密主密钥通过环境变量注入（prod 为空直接启动失败；dev 在 `application-dev.yml` 有本地兜底值 `youyu-local-dev-crypto-key-change-me`，本机可不设，但**换过主密钥后旧密文无法解开，需在页面重填 Key**）：

```powershell
$env:YOUYU_CRYPTO_MASTER_KEY="your-local-master-key"   # Windows PowerShell
$env:SPRING_PROFILES_ACTIVE="dev"
```

编译、测试与启动（只改 AI 模块时用模块级命令，不跑全量 `clean install`）：

```bash
# 改了公共模块（common / framework / starter）或首次拉代码时，才需要全量 install 一次
mvn clean install -DskipTests

# AI 模块编译与单测（单测用 MockChatModel，不联网、不花 token）
mvn -o -pl youyu-ai/youyu-ai-impl test

# 启动 AI 服务（端口 9010）
mvn spring-boot:run -pl youyu-ai/youyu-ai-bootstrap
```

### 7.3 验证与直连调试

- 健康检查：`curl http://localhost:9010/actuator/health`；dev 接口文档：`http://localhost:9010/doc.html`。
- 先在管理端「AI 模型配置」配好提供商与至少一个启用的 CHAT 模型并点「测试」连通，再调业务接口。
- **直连 9010 绕过网关时**（网关路径为 `/api/ai/**`），Controller 挂在 `/text`、`/provider`、`/conversation` 等，需自己补身份头与摘要头（缺 `YY-Digest` 会被网关式拦截为 400 `digest.required`）：

```bash
curl -X POST http://localhost:9010/text/polish \
  -H "Content-Type: application/json" \
  -H "YY-User-Id: 1" \
  -H "YY-User-Type: STAFF" \
  -H "YY-Digest: sha-256=:..." \
  -d '{"originalText":"这个产品很好用","style":"marketing","targetLanguage":"zh"}'
```

### 7.4 生产部署要点

- Nacos 创建 `ai-service.yaml`（Group `DEFAULT_GROUP`，参考仓库 `nacos-config/ai-service.yaml`）；provider / 模型 / 路由仍在 DB 配置，不放 YAML。
- 必须设置环境变量 `YOUYU_CRYPTO_MASTER_KEY`（强随机值，勿提交仓库）与 `SPRING_PROFILES_ACTIVE=prod`。
- 生产已关闭 springdoc / knife4j；通用 K8s 优雅停机、探针与滚动发布见 [K8s部署与优雅停机](../../部署文档/K8s部署与优雅停机.md)。

### 7.5 常见问题排查

| 问题 | 排查 |
| --- | --- |
| dev 启动报 Nacos 连接失败 | dev 的 `application-dev.yml` 已关闭 Nacos 配置与注册；若仍连说明 profile 不是 dev，检查 `SPRING_PROFILES_ACTIVE` |
| `Invalid API key` / 调用失败 | 管理端点「测试」；查服务端日志原始异常；SQL `SELECT p.provider_code, p.enabled, p.config_version, p.health_status, m.model_code, m.enabled AS model_enabled FROM yy_ai_provider_config p LEFT JOIN yy_ai_model_config m ON m.provider_id = p.id AND m.delete_time = 0 WHERE p.delete_time = 0` 确认提供商启用、key 非空且用**当前**主密钥加密、存在启用的 CHAT 模型 |
| 手写 SQL 改了配置但调用没变 | 手写 SQL 不经过应用，不会自动广播；需发 CacheSync 消息（见 6.3），并确认 `youyu.cache-sync.enabled=true` 且日志出现「收到缓存同步消息 [ai:config]」 |
| 端口 9010 被占用 | Windows：`netstat -ano` 查 PID；或改 `server.port` |
| 依赖解析失败 / 本地仓库路径 | 本机 Maven 本地仓库若自定义在 `settings.xml`，按本机 `mvn -o` 离线编译；网络可用时先 `mvn -pl youyu-ai/youyu-ai-bootstrap -am test-compile` |
| 检索报 `pdb.jieba` / 向量类型不存在 | PostgreSQL 实例未启用 ParadeDB `pg_search` 或 `pgvector` 扩展，或连错库；确认在 `youyu_db` 执行了初始化脚本 |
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

## 十、注意事项

1. **密钥安全**：API Key 只以密文落库（`@EncryptedField`），读接口只回掩码与 `hasApiKey`；主密钥 `YOUYU_CRYPTO_MASTER_KEY` 只能经环境变量注入，禁止与密文同库、禁止提交仓库。
2. **正文口径**：聊天消息永远存原文（业务数据）；只有调用账本的 `request_content` / `response_content` 受 `youyu.ai.call-log.content-enabled`（默认 `false`）控制，开启后按 `content-max-length`（默认 2000）截断。含手机号 / 地址等敏感字段不进上下文摘要；工具结果经 `ToolPayloadPolicy` 白名单脱敏。
3. **旁路与降级**：AI 不进入商品浏览 / 下单 / 秒杀主链路。单轮对话不做自动模型切换；检索规划失败降级直答原问题（`PLAN_FAILED`），query embedding 失败 / 超时降级纯词项检索，订单摘要拉取失败静默降级为空；都失败时以明确错误码结束并落账。
4. **用量与成本**：token 取模型返回的真实 `Usage`，不做字符数估算；成本按实际执行模型单价（分 / 千 token）以整数微元（1 微元 = `10^-6` 元）计算，公式 `(prompt × 输入单价 + completion × 输出单价) × 10`。`yy_ai_usage_stats` 按 `user_id + scene_code + stat_date` 聚合今天 + 昨天，先删后插幂等。记账异常只打 error 日志，不影响主调用。
5. **依赖升级注意**：okio / okhttp 版本冲突、Redisson Spring Data 后缀、MyBatis-Plus 包名、SAA 传递依赖裁剪等坑见 [技术选型](./技术选型.md) 第四、五节，升级版本前先读。

## 相关文档

| 文档 | 负责内容 |
| --- | --- |
| [模块结构](./模块结构.md) | 包结构、DDD 分层、ReactAgent 装配与三层上下文存储 |
| [技术选型](./技术选型.md) | 版本矩阵、OpenAI 兼容差异、依赖坑与官方装配取舍 |
| [SpringAI官方装配笔记](./SpringAI官方装配笔记.md) | 官方 `spring.ai.*` 多 provider 装配机制、Bean 多实例对照与配置示例专题笔记 |
| [RAG与知识库设计](./RAG与知识库设计.md) | 知识库 1:N 与 ACL、归一化切块、词项 / 向量 / RRF 检索与溯源设计 |
| [知识库评测与回归](./知识库评测与回归.md) | 评测后台与 CLI 使用说明、用例规范、基线报告与待复核清单 |
| [AI模块规划](./AI模块规划.md) | 产品边界、核心设计决策与未完成任务 Roadmap |
| [待办清单](../../待办清单.md) | 当前具体待办事项（含 AI 模块小节）与勾选状态的唯一维护处 |

外部参考：[Spring AI 官方文档](https://spring.io/projects/spring-ai) · [阿里云百炼 / 通义千问](https://help.aliyun.com/zh/dashscope/) · [OpenAI API](https://platform.openai.com/docs)