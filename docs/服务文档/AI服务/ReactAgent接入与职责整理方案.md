# AI 会话 ReactAgent 接入与职责整理方案

编写日期为 2026-12-16。本文是实施方案，**已于 2026-12-16 实施完成**（`mvn -pl youyu-ai/youyu-ai-impl test` 通过，41 个测试全绿）。

同日修订：第三、四、六、七章已按 Maven Central 上 `spring-ai-alibaba-agent-framework 2.0.3.0`、`spring-ai-alibaba-graph-core 2.0.3.0` 的源码核对结果更新。实施时相对方案的落地差异：

- 模型参数（model/temperature/maxTokens）与系统提示一起由 `RequestContextInterceptor` 按轮通过 `ModelRequest` 注入，不使用 `Builder.chatOptions`；`AiChatClientRegistry` 无需新增暴露 ChatModel 的方法，适配器直接复用 `clientOf(config)` 返回的 ChatClient。
- 吐字后中断的状态修复在适配器内当场完成：`updateState + ReplaceAllWith` 写回「本轮提问 + 半截回答」，下一轮上下文直接一致，无需再从业务消息表补录。
- MySQL 定向清理先 `release`（清 latest-checkpoint 缓存；该缓存框架默认关闭）再 `DELETE FROM GRAPH_THREAD WHERE thread_name = ?`（检查点外键级联删除）；检查点必须使用 MySQL，配置或初始化失败直接启动失败，禁止静默降级到内存。
- 同会话在途互斥同时保护删除会话（生成中删除返回 `AI_CONVERSATION_BUSY`）；多实例用 `RedisUtil.attemptInWatchdogLock`，删除事务提交后才释放锁。

## 一、目标与范围

会话执行统一使用 Spring AI Alibaba 的 ReactAgent，减少当前手写单节点图及其状态搬运代码，让应用服务集中处理会话业务。

本次整理覆盖已实现的聊天功能，包括多轮上下文、流式输出、提供商降级、聊天记录、调用用量、会话删除和状态持久化。文本润色与生成继续使用现有 ChatClient 同步调用，提供商配置与场景路由保持原有功能。

摘要压缩、工具、RAG、MCP、Skills、文件系统和人机交互均属于后续按需启用的能力，本次只采用 ReactAgent 已有扩展方式，不提前编写节点、插件或业务入口。

预期收益是减少执行代码和状态转换，明确失败边界。类数量、包层数和方法行数不作为完成标准。

## 二、已确认的现状

| 项目 | 当前代码 | 本方案处理 |
| --- | --- | --- |
| 聊天执行 | ConversationGraphFactory 手工连接 START → assistant → END | 直接调用 ReactAgent，由框架维护内部图 |
| 模型调用 | AssistantNode 使用 ChatClient.stream() | 交给 ReactAgent，保留必要的模型配置与流事件适配 |
| 上下文 | 每次从消息表读最近 10 条，再写入图 state | 会话上下文由 Agent 状态维护，保留最近 10 条的请求窗口语义 |
| 执行身份 | 每次 requestId 对应一个 threadId | conversationId 对应稳定 threadId，requestId 标识单次调用 |
| 状态持久化 | MysqlSaver，成功后释放本次运行检查点 | 同一会话跨请求使用 saver，删除会话时清理对应状态 |
| 聊天记录 | 会话表、消息表保存页面所需数据 | 继续保留完整原文、列表、详情和删除能力 |
| 调用用量 | RUNNING → SUCCESS / PARTIAL / FAIL | 保留现有统计语义，核对真实模型与 usage |
| 轮数上限 | 默认 20，保存完整或部分助手回答后递增 | **后续调整：已移除会话轮数上限**；`turn_count` 仅保留作展示计数 |

核心代码入口可参见 [AiChatApplicationService](../../../youyu-ai/youyu-ai-impl/src/main/java/com/youyu/ai/application/service/AiChatApplicationService.java)、[ConversationAgent](../../../youyu-ai/youyu-ai-impl/src/main/java/com/youyu/ai/domain/service/ConversationAgent.java) 与 [ReactAgentConversationAdapter](../../../youyu-ai/youyu-ai-impl/src/main/java/com/youyu/ai/infrastructure/external/adapter/agent/ReactAgentConversationAdapter.java)（原手写单节点图的 `ConversationGraphFactory` / `AssistantNode` / `GraphKeys` / `StreamSinkRegistry` 已删除）。

现状里的两处事实已核实：用户消息当前 `request_id` 为 null，删除会话按消息表 `request_id` 清理正文时，首段输出前失败的调用记录不会被清到；会话表 `turn_count` 注释写"用户消息数"，实际按助手回答递增。

### 轮数口径

> **2026-12-17 更新**：按业务口径已移除会话 20 轮硬限制（长会话上下文由摘要压缩控制），同时补上多实例同会话互斥锁（`RedisUtil.attemptInWatchdogLock`）。下文保留最初的方案记录供对照。

[AI产品功能规划](./AI产品功能规划.md) 的 F-A2 曾写会话轮数上限暂定 20；现已取消。

| 计数 | 实际含义（2.0.3.0 已核对） | 当前用途 |
| --- | --- | --- |
| 会话 turnCount | 已保存的完整或部分助手回答数 | 仅展示/统计计数，不做截断；首段输出前失败不增加 |
| ModelCallLimitHook.runLimit | 单次 Agent 执行（同一个 RunnableConfig 对象）内的模型调用次数 | 固定为 1（常量，暂无外部配置），显式配 `ExitBehavior.ERROR` |
| ModelCallLimitHook.threadLimit | 与 runLimit 一样记在 `RunnableConfig.context()`，不落检查点，不跨请求累计 | 不配置：2.0.3.0 没有"同一 thread 跨执行累计"语义 |

`ModelCallLimitHook` 默认 `exitBehavior = END`，触发时会往 messages 塞一条 `"Model call limits exceeded: ..."` 的助手文本并正常结束，可能被当成功回答落库。使用时必须显式 `ERROR`。

接入工具后，一次用户提问可能对应多次模型调用，两个计数不能直接互换。上下文窗口控制本次模型输入，与 `turn_count` 无关。

数据库当前把 turn_count 注释为"用户消息数"，与实际递增位置不同。实施时将注释与代码口径对齐，不改变计数行为。

## 三、ReactAgent 的接入方式

### 依赖与装配

已核对：`com.alibaba.cloud.ai:spring-ai-alibaba-agent-framework:2.0.3.0` 已在 Maven Central，与项目 graph-core 2.0.3.0、Spring AI 2.0.3 对齐。本次实际用到的类都在该版本里：`ReactAgent`（`com.alibaba.cloud.ai.graph.agent`）、`ModelInterceptor` / `ModelRequest`、`RunnableConfig`、`MysqlSaver`、`MemorySaver`。原稿预留的"消息窗口 Hook""流式降级的模型拦截器"在该版本均不可用，替代方案见后文。

- 根 pom 的 dependencyManagement 增加 agent-framework（沿用 `${spring-ai-alibaba.version}`），youyu-ai-impl 声明依赖。
- agent-framework 以 compile 范围带入 `com.alibaba:fastjson:1.2.83`（老 fastjson，项目用 fastjson2）、`a2a-java-sdk-client`、`flexmark-html2md-converter`、`httpclient5`、`snakeyaml`、`caffeine`、`commons-lang3`。接入后用 dependency:tree 核对，确认未使用的一律 exclude（fastjson 优先核实）。
- 继续复用现有 OpenAI 兼容模型构建逻辑、提供商配置快照和 CacheSync。`AiChatClientRegistry` 增加暴露 `ChatModel` 的方法（`ReactAgent.Builder` 接收 `ChatModel` / `ChatClient`），文本接口和连通性测试继续使用 ChatClient。
- 装配入口集中在一个 Agent 适配实现内。Agent 的复用依据配置版本和实际调用参数（provider、model、temperature、maxTokens）确定；用户、conversationId、productId、事件回调不写入共享实例的可变字段。productId 通过 `RunnableConfig.metadata` 传入（见"历史与上下文"）。
- 最小验证：用 MockChatModel + MemorySaver 跑通 `ReactAgent.invoke/stream`、跨轮状态读取、检查点内容与数量。

### 调用链与职责

```mermaid
flowchart LR
    HTTP[AiChatController] --> APP[AiChatApplicationService]
    APP --> PORT[ConversationAgent 接口]
    IMPL[ReactAgentConversationAdapter] -. 实现 .-> PORT
    IMPL --> AGENT[SAA ReactAgent]
    AGENT --> MODEL[现有提供商模型]
    AGENT --> SAVER[框架 saver]
    APP --> REPO[现有 Repository 接口]
```

| 层 | 负责的内容 |
| --- | --- |
| interfaces | 登录身份、入参校验、SSE 编码、最终错误事件 |
| application | 会话归属、会话创建、同会话互斥（`RedisUtil.attemptInWatchdogLock`）、目标解析、路由选择、调用 Agent、业务记录和事务边界 |
| domain | 会话是否允许继续、场景回落、提供商可用性、成本计算、Repository 与会话执行端口 |
| infrastructure | ReactAgent 装配、拦截器、模型参数、流事件转换、saver 与定向清理实现 |

会话执行端口只表达"在指定会话中流式回答一次"的业务能力，定义在 domain，基础设施提供一个实现。复用 ChatStreamEvent 表达流事件，输入和最终结果按实际字段形成必要的参数对象，不让应用层传 GraphKeys 或读取 OverAllState。具体包名沿项目端口约定落地。

端口返回的实际调用信息应覆盖提供商、模型、usage 和本次计价配置快照。异常路径同样保留这些信息，避免失败后重新读取已变化的提供商配置来推算本次调用事实。现有流式异常可调整后复用。

除这一个执行端口外，不扩展通用 AgentGateway、工作流引擎、节点工厂或多实现策略体系。Conversation 只增加已有的会话规则，ChatMessage 继续承担消息事实，不为充血模型增加无实际用途的方法。

### 会话身份与持久化

同一用户同一 conversationId 使用稳定 threadId，采用 `ai-chat/{userId}/{conversationId}`（长度远小于 `GRAPH_THREAD.thread_name` 的 255；`thread_id` 列是框架生成的 UUID）。threadId 由后端在归属校验通过后生成。requestId 每次发送重新生成，用于日志和调用明细，不能替代 threadId。

saver 使用现有 MySQL 能力。同一会话一次回答结束后保留状态，关闭页面、重开页面和服务重启后都应能延续上下文。成功回答后释放检查点的逻辑（`releaseCheckpoint` 与删除会话里按 requestId 释放）全部删除。

已核对 `MysqlSaver` / `BaseCheckpointSaver`：

- `release()` 只是把 `GRAPH_THREAD.is_released` 置 TRUE，线程行和 `GRAPH_CHECKPOINT` 正文全部保留；没有任何公开的按线程删除 API（只有 protected 的 `deleteCheckpoints`）。
- 因此删除会话时，业务事务提交后由基础设施持久层用定向 SQL 按 `thread_name` 删除 `GRAPH_CHECKPOINT` 与 `GRAPH_THREAD` 行（外键已带 `ON DELETE CASCADE`，删线程行即可；顺序按外键约束处理）。若 `GraphCheckpointConfig` 启用了 latest-checkpoint 缓存，删除后必须一并失效，否则可能读回已删状态——实施时确认当前配置是否启用。
- 检查点保留：每轮至少产生 2 个检查点（默认必挂的 InstructionAgentHook 的 beforeAgent 节点一个、模型节点一个），每个都是完整状态的克隆，而 messages 只增不减，20 轮会话在 `GRAPH_CHECKPOINT` 里是 O(n²) 文本。每次调用在 `RunnableConfig` 上设 `checkpointsNumRetained`（如 1）限制保留条数，并用 MySQL saver 验证生效。
- 同会话并发：稳定 threadId 后，同一会话两个在途请求会从同一检查点各自追加，互相覆盖或重复提问；后端目前没有任何串行保护，双标签页或并发重发即可触发。本次在应用层做单会话在途互斥：同一 conversationId 已有进行中的生成时拒绝新请求（明确的业务提示），不引入分布式锁或补偿系统。

### 历史与上下文

| 数据 | 用途 | 持有方 |
| --- | --- | --- |
| 会话与消息表 | 完整历史展示、归属、删除、轮数、商品关联 | 项目业务代码 |
| Agent 消息状态 | 下一轮推理上下文与执行现场 | ReactAgent 与 saver |
| 调用记录 | 用量、成本、状态、耗时、trace | 项目业务代码 |

每轮只把本次新增提问交给 Agent，不再从业务消息表拼接一份相同历史。业务消息表中的完整原文继续保存，框架上下文裁剪不改变页面历史。

**请求窗口（最近 10 条）**：2.0.3.0 没有内置的按条数消息窗口 Hook——内置只有 `SummarizationHook`（按 token 阈值摘要）、`ContextEditingInterceptor`（只清工具结果）、`ModelCallLimitHook`。窗口必须自定义，且实现为 **ModelInterceptor**：在本次模型请求上裁剪 `request.getMessages()`，不碰图状态。不要用 `MessagesModelHook` 裁剪——Hook 的更新会经 `ReplaceAllWith` 写进状态并落入检查点，是永久裁剪持久状态，不只是本次输入。裁剪规则沿用现有口径（取最近 10 条，首条不是用户消息则继续裁到用户消息起头，再接本轮提问）。

**系统提示与 productId**：不使用 `instruction` / `systemPrompt`——都是构建期静态字段，且 InstructionAgentHook 每轮把 `AgentInstructionMessage` 追加进 messages 并整表替换落检查点，历史状态会越积越多。同样用 ModelInterceptor 实现：`AgentLlmNode` 会把 state 数据和 `RunnableConfig.metadata` 合进 `ModelRequest.context`，拦截器从中读本轮 productId 与系统提示，返回 `ModelRequest.builder(request).systemMessage(...).build()`。商品可在同一会话内切换，不污染状态与其他会话。

**提交语义（2.0.3.0 已核对）**：

- ReactAgent 默认无条件挂 `InstructionAgentHook`（BEFORE_AGENT，hook 节点先于模型节点执行）。即使未设 instruction，它也整表回写一次；节点完成后 `NodeExecutor` 立即合并状态并保存检查点，此时状态里已经有本轮提问。
- 模型节点正常完成：聚合后的 AssistantMessage 与本轮提问一起写入检查点。
- 流式中断（Flux onError）：不写模型节点检查点，状态停在 before-agent 那个检查点——只有本轮提问，没有半截回答。
- 推论一：模型失败后在同一 threadId 上重试或降级，messages 的追加策略会把同一提问再追加一次。**降级/重试前必须在适配器把状态恢复到本轮调用前**（去掉本轮提问，或回到本轮之前的检查点），再重新执行。
- 推论二：半截回答不会自动进入 Agent 状态（业务表有、状态没有）。下一轮由适配器把业务表最近一条"提问 + 半截回答"补进本轮输入，让模型上下文与页面历史一致；这类一次性状态修正只放在适配器里。

**同步异常**：`AgentLlmNode` 流式分支会把创建流阶段的异常 catch 成一条 `"Exception: ..."` 的普通 AssistantMessage（框架的重试/降级拦截器就是靠这个前缀识别的）。自定义 ModelInterceptor 里识别这种响应并转抛，避免被当成功回答提交状态、按 SUCCESS 记账；订阅后发生的错误走 Flux onError，不受影响。

**usage**：流式分支不往 state 写 token 用量（非流式才写）。用量从流事件的 `NodeOutput.tokenUsage()` 取最后一次非零值，取不到记 0。

第二轮已接入摘要压缩 Hook（见第九章），请求级窗口改为兜底上限并始终保留摘要与首条用户提问。

## 四、现有功能的处理边界

### 应用服务主流程

1. 取登录身份，创建会话或校验归属；同一 conversationId 有在途生成时拒绝（多实例用分布式锁）。
2. 解析场景和提供商配置，生成本次 requestId，发送 meta 事件。
3. 保存本次用户消息与 RUNNING 记录，用户消息关联 requestId。
4. 调用会话执行端口，转发增量文本并收集本次实际调用结果。
5. 在短事务中保存助手消息并递增轮数，独立结算调用记录。
6. 按现有协议发送 sources 和 done，失败由接口层发送一次 error。

主方法保留这条顺序。提示词构建、模型运行、拦截器与框架状态读取收进适配实现，应用服务不再关心图的内部状态结构。

### 提供商降级与流式失败

保留"首段输出前允许一次提供商降级，已有输出后不再切换"的规则。

不使用框架的 `ModelFallbackInterceptor`：2.0.3.0 的实现把 `modelResponse.getMessage()` 强转 `Message`，流式下那是 `Flux<ChatResponse>`，每次都会 ClassCastException 被当成主模型失败，随后阻塞调用 `fallbackModel.call(prompt)`——用户收不到增量，且降级模型在构建期固定。`ModelRetryInterceptor` 流式兼容，但只重试同一模型、默认只识别网络类报错，且会改变"失败即降级"的现有策略——本次也不用。

降级在单一适配实现内完成：首段输出前失败 → 把状态恢复到本轮调用前 → 按降级提供商解析请求参数 → 对同一输入重新执行；仍失败则抛降级这次的真实异常，账本维持主提供商 FAIL。

每次执行在 `RunnableConfig` 上配 `ModelCallLimitHook`（仅 `runLimit`，显式 `ExitBehavior.ERROR`），防止将来接入工具后的循环放大调用次数。

请求参数在本次实际使用的提供商上解析，未配置场景模型覆盖时使用该提供商默认模型。指定了模型覆盖时沿用该配置，厂商不支持则明确失败。

| 情况 | 业务结果 |
| --- | --- |
| 完整回答 | 保存完整消息，轮数加一，调用记录 SUCCESS |
| 首段输出前主提供商失败 | 有可用降级配置时尝试一次，失败不增加业务轮数 |
| 已有输出后模型中断 | 保存部分消息，轮数加一，调用记录 PARTIAL，不再换提供商 |
| SSE 客户端断开 | 保持当前继续生成并保存的行为，生成完成则记 SUCCESS |
| 提供商配置不可用 | 在模型调用前失败，不伪造模型调用记录 |

SSE 是否停止生成属于单独的产品取舍，本次不改变。PARTIAL 以模型执行中断为判断依据，不能从已累积文本推断客户端一定收到这些文本。

### 保存结果与事务

模型执行和数据库保存使用独立的异常边界。模型调用成功后的保存异常不能进入"模型断流"分支再次保存回答。

助手消息保存与轮数递增使用同一短事务。可在应用服务中使用 TransactionTemplate，避免为事务转发再增加一组服务。整个流式调用不持有数据库事务。

调用记录维持模型执行事实。模型完整成功、业务消息保存失败时，记录仍反映模型成功和实际费用，接口报告保存失败，日志带 conversationId、requestId 和 traceId。记账失败延续当前只记错误日志的语义，不增加 MQ 或补偿系统。

### 用量与会话删除

同步和流式路径统一按模型返回 usage 计算成本，缺失时记 0。删除 AssistantNode 中"每个文本片段补 1 个 token"的估算，不把片段数计入真实用量。账本中的模型采用实际执行模型，不能直接使用提供商默认模型覆盖场景配置。

删除会话时，在本地事务中删除消息、更新会话状态并清除对应调用正文，保留统计元数据。用户消息也关联 requestId，确保首段输出前失败的调用也能参与正文清除。事务提交后清理该会话的 Agent 状态（定向删除检查点与线程行，含缓存失效），失败日志携带 threadId，供定位处理。

## 五、文件处理清单

| 文件或组件 | 计划 |
| --- | --- |
| AiChatApplicationService | 保留用例流程、会话操作、短事务和调用记录，增加单会话在途互斥，移除图框架依赖 |
| ConversationGraphFactory | 已由 ReactAgent 装配取代并删除 |
| AssistantNode | 已删除；模型执行交给 Agent，降级、状态恢复与用量适配收进适配实现 |
| GraphKeys | 已删除，稳定 threadId 在 `ConversationAgent.threadId` 生成 |
| StreamSinkRegistry | 已删除，直接消费 `ReactAgent.stream` 的流事件 |
| GraphCheckpointConfig | 保留并移到 `adapter/agent`，saver 装配不变（stateSerializer 与 Agent 编译一致；latest-checkpoint 缓存保持框架默认关闭） |
| AiStreamAbortedException | 已移到 `domain/model`，带 `ChatRunMeta`（实际提供商、模型、单价、usage） |
| AiChatClientRegistry | 不调整，适配器与文本接口共用 `clientOf(config)` |
| 新增：会话执行端口与 ReactAgent 适配实现 | `domain/service/ConversationAgent` + `adapter/agent/ReactAgentConversationAdapter`；内含请求态系统提示、上下文窗口、异常文本兜底三个 ModelInterceptor，以及降级前/中断后的状态修复 |
| 新增：检查点定向清理（基础设施持久层） | `ConversationStateStore` 端口 + `ConversationStateStoreImpl`，按 thread_name 删除 `GRAPH_THREAD`（`GRAPH_CHECKPOINT` 级联删除） |
| Conversation | 承载会话基础属性，不承载轮数检查、事务、saver 或框架状态 |
| AiStreamReaperTask | 保留 RUNNING 记录收尾，移除按 requestId 释放检查点的逻辑 |
| sql/init-ai.sql | 只改注释：turn_count 口径、GRAPH 表 thread_name 示例、用户消息 request_id 说明，无 DDL 变更 |
| AiTextApplicationService、配置管理、日聚合 | 保持现有功能，适配必要的模型构建签名，不扩大重构范围 |
| API、SDK、其他服务 | 本方案不调整模块划分或跨服务契约 |

Graph 仍可作为 ReactAgent 的传递依赖存在。删除对象是项目自写的单节点编排，依赖清理以 dependency:tree 为依据。

## 六、实施顺序

1. 已完成：2.0.3.0 的 Agent 构建、流事件、Hook 与拦截器、saver 行为核对（结论见第三、四章）。
2. 接入 agent-framework 依赖，用现有 MockChatModel + MemorySaver 做最小验证：invoke/stream、跨轮状态、检查点内容与数量、自定义拦截器、`checkpointsNumRetained`。不连接真实厂商。
3. 在基础设施完成单一适配实现：请求态系统提示与 productId、上下文窗口、异常兜底、usage 读取、失败后状态恢复与降级，验证跨轮、商品切换、主备模型和异常状态。
4. 调整应用服务与 Conversation：同会话在途互斥、独立异常边界和结果保存短事务，保证完整与部分回答均只写入一次。
5. 切换会话 threadId、删除逻辑与检查点定向清理，收尾任务只处理超时调用记录，更新 SQL 注释。当前项目无需存量迁移脚本。
6. 删除被替代的图节点、state key、回调注册表、重复历史装配和对应测试，复核依赖树。
7. 更新 AI服务说明、模块结构、技术选型、快速参考和相关规划中的执行方式、状态生命周期与计数口径。

实际执行验证：`mvn -pl youyu-ai/youyu-ai-api install -DskipTests`（`AiI18nKey` 新增 `AI_CONVERSATION_BUSY`）后 `mvn -pl youyu-ai/youyu-ai-impl test` 通过；`ReactAgentConversationAdapterTest` 用真实 ReactAgent + MemorySaver + MockChatModel 覆盖了跨轮状态、请求级窗口不裁剪状态、参数覆盖、同步异常兜底、首段输出前降级/失败的状态恢复、吐字后中断的现场与状态修复、检查点保留条数。MySQL saver 定向清理 SQL 与真实厂商连通性未在单测中启动验证。

## 七、验收与验证

| 场景 | 验收要点 |
| --- | --- |
| 新建、续聊与重新打开页面 | 同会话延续上下文，本轮提问只进入一次，页面完整历史保留 |
| 重建 Agent 与服务重启 | 使用相同 threadId 和 saver 后能读取此前会话状态 |
| 两个用户、两个会话与商品切换 | 状态互不混用，归属校验先于 Agent 访问，本轮商品锚点准确 |
| 历史窗口与摘要 | 摘要触发后保留首条提问、摘要与最近几轮完整问答；摘要不会因窗口裁剪丢失；摘要失败不压缩、不丢历史 |
| 长会话 | 不设会话轮数上限；上下文超阈值时摘要压缩保留最近几轮，历史消息仍完整可查 |
| 主提供商失败后降级 | 只出现一份回答，Agent 状态只含一条本轮提问，实际提供商、模型、计价配置一致 |
| 同步异常（如参数非法） | 按失败处理，不落一条 `"Exception: ..."` 的助手回答，不记 SUCCESS |
| 流式中断与 usage 缺失 | 部分文本仅保存一次，状态 PARTIAL，缺失用量记 0；下一轮上下文补齐该半截回答 |
| 检查点保留 | `checkpointsNumRetained` 生效，单会话检查点数有上界 |
| 同会话并发 | 第二个在途请求被拒绝，状态不被覆盖 |
| 结果保存异常 | 不重新执行模型，不重写助手消息，消息与轮数事务回滚 |
| 客户端断开 | 按当前策略继续生成并落库，不误记为模型中断 |
| 删除会话 | 页面消息、调用正文和 `GRAPH_CHECKPOINT`/`GRAPH_THREAD` 中的对话内容清除，统计元数据保留 |
| 收尾超时 RUNNING | 只结算过期运行记录，不释放仍在使用的会话上下文 |
| 文本与配置回归 | 润色、生成、模型配置和配置刷新保持原有功能 |

默认使用已有 MockChatModel、MemorySaver 和仓储替身覆盖行为，状态类断言直接检查 MemorySaver 里的检查点内容。MySQL saver 的重建读取、保留条数与定向清理另做聚焦验证，验证范围限于框架状态存储，不启动整套微服务。涉及 TransactionTemplate 的回滚语义使用最小事务配置验证。

实施完成后使用 Java 25 编译并运行受影响模块测试。

```powershell
mvn -pl youyu-ai/youyu-ai-impl test-compile
mvn -pl youyu-ai/youyu-ai-impl test
```

依赖调整后额外核对 AI impl 的 dependency:tree。若 api 契约未变，无需构建其他服务或执行全量 clean install。

完成时提供修改文件、测试命令与结果，以及数据库状态验证结果。

## 八、参考依据

| 来源 | 用途 |
| --- | --- |
| [AI产品功能规划](./AI产品功能规划.md) | F-A2 已取消 20 轮上限、聊天记录、商品上下文和删除语义 |
| [DDD分层](../../架构/DDD分层.md) | 应用层编排、领域规则、依赖倒置和基础设施职责 |
| [AI开发规范](../../规范/AI开发规范.md) | 复用框架、按需抽象、避免扩大范围 |
| [测试规范](../../规范/测试规范.md) | Java 25、模块级验证、默认不启动整套服务 |
| SAA 2.0.3.0 源码制品（Maven Central 的 sources jar） | 本版结论的直接依据：`ReactAgent` / `InstructionAgentHook` / `AgentLlmNode` / `NodeExecutor` / `ModelFallbackInterceptor` / `ModelRetryInterceptor` / `ModelCallLimitHook` / `MysqlSaver` |
| [SAA 2.0.x Agent 文档](https://www.java2ai.com/docs/2.0.x/frameworks/agent-framework/tutorials/agents/) | ReactAgent 接入背景参考，具体行为以 2.0.3.0 源码为准 |
| [SAA 2.0.x Memory 文档](https://www.java2ai.com/docs/2.0.x/frameworks/agent-framework/tutorials/memory/) | threadId、会话状态与 saver |
| [SAA 2.0.x Hooks 文档](https://www.java2ai.com/docs/2.0.x/frameworks/agent-framework/tutorials/hooks/) | 摘要、次数限制和人工交互扩展（文档中的消息窗口、降级描述与 2.0.3.0 实现有出入，已按源码修正） |
## 九、第二轮补充：会话摘要压缩（已实施）

对话变长后不再只靠固定条数窗口裁剪，接入 SAA `SummarizationHook` 做状态级摘要压缩：

| 组件 | 职责 |
| --- | --- |
| `ConversationSummaryHook`（`BEFORE_MODEL`） | 包装 SAA `SummarizationHook`：token 阈值触发；保留首条用户提问 + 中文摘要 `SystemMessage` + 最近几轮完整问答，`UpdatePolicy.REPLACE` 写回检查点 |
| `SummaryChatModel` / `SummaryUsageTracker` | 摘要调用的模型包装与用量统计；摘要调用 token 累加进本轮 `ChatRunMeta` |
| `RequestContextInterceptor` | 把摘要 `SystemMessage` 折叠进最前面的系统提示并从消息列表移除，兼容只接受首条 system 的厂商 |
| `ContextWindowInterceptor` | 降级为请求级兜底上限（默认 20 条），首个用户提问始终保留，不碰状态 |

相对 SAA 默认实现的必要修正：

1. **失败不丢历史**：SAA 摘要异常时会写入 `Summary generation failed: ...` 并裁掉旧消息；
   这里由 `SummaryChatModel` 标记失败（异常或空摘要），Hook 返回原消息列表不压缩，状态保持不动。
2. **保留边界按整轮对齐**：SAA 按条数切可能落在 `AssistantMessage`；这里把裁剪点向前对齐到最近的 `UserMessage`，
   保证最近保留的是完整问答轮次。
3. **摘要用量入账**：摘要模型 `call()` 的 usage 通过线程内 tracker 写回本轮元数据，与正文用量一起计费。
4. **避免空摘要**：消息数不足 `summary-keep-messages + 2` 时不触发，避免只保留首条提问却生成无意义摘要。

配置项：`summary-enabled`（默认 true）、`summary-trigger-tokens`（默认 1000，中文按 `summary-chars-per-token=2` 估算）、
`summary-keep-messages`（默认 6 ≈ 最近 3 轮）、`summary-chars-per-token`（默认 2）、`context-messages`（兜底默认 20）。
摘要为永久压缩（写入检查点），下一轮经系统提示继续使用；摘要失败不改变状态，下一轮达到阈值会再次尝试。

## 十、第三轮补充：模型级配置与 H5 指定模型（已实施）

不同模型上下文窗口不同，摘要/窗口参数从全局 YAML 移到数据库模型级：

1. **表**：新增 `yy_ai_model_config`（`provider_code + model_code` 唯一，逻辑删除），字段含
   `display_name`、`enabled`、`context_window_tokens`、`context_messages`、`summary_enabled`、
   `summary_trigger_tokens`、`summary_keep_messages`、`summary_chars_per_token`、`config_version`。
2. **管理端**：`/ai/model/list|create|update|delete`（复用 `ai:provider:*` 权限），admin「AI 模型配置 → 模型配置」页签维护；
   写后广播 `ai:config` 同时刷新 `ModelCatalog`；提供商下仍有模型时禁止删除提供商。
3. **H5 链路**：
   - `GET /ai/conversation/bootstrap` 新增 `models`（启用且所属提供商可用的模型：id / providerCode / modelCode / displayName / contextWindowTokens）。
   - `POST /ai/conversation/chat/stream` 请求体新增可选 `modelId`：
     传了用该模型配置的 provider + model + 策略（不存在/停用/提供商不可用直接拒绝）；
     没传沿用场景路由兜底（自动模型路由后续再做），若 `providerCode + 实际模型` 命中启用模型配置则沿用其策略，否则用默认策略。
4. **执行层**：`ConversationPolicy` 随 `ChatRunRequest` 传入；`ReactAgentConversationAdapter` 不再读全局 summary/context YAML，
   `AgentKey` 纳入策略，`ContextWindowInterceptor` / `ConversationSummaryHook` 按请求策略构建；
   `SummaryChatModel` 调用时按所选模型覆盖 `Prompt` 的模型参数，摘要 usage 仍计入本轮账本。
