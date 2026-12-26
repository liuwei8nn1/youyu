# AI 模块规划（产品 + 工程 Roadmap）

> **2026-12-25 配置模型已改造**：取消默认厂商与默认模型；`yy_ai_provider_config` 只保留接入信息，模型与单价归属 `yy_ai_model_config`，`yy_ai_scene_route` 改为 `model_id`（路由模型不可用时按排序取第一个可用 CHAT 模型）。本文中涉及旧默认模型 / `fallback_code` / `embedding_price_per_1k` 的历史描述仅作演进记录，现状以 [AI服务说明](./AI服务说明.md) 第 6 章为准。

> 本文件是 `youyu-ai` 的唯一规划文档，合并了原《AI 产品功能规划》与《AI 模块规划》：
> 第一 ~ 三章回答「做什么、给谁用、边界与阶段」，第四 ~ 九章回答「现状、配置方案、AI-xx 任务与顺序」。
> 定位：开源脚手架项目，非线上产品。验收标准围绕「别人能跑通、维护者能讲清楚」。

**当前阶段**：Phase B（平台政策资料库与 RAG）**阶段一 地基已完成并验收（2026-12-21）**，下一步 **阶段二 检索接入**（意图路由 / 片段注入 / sources 溯源 / 用户端引用渲染），再做阶段三 评测调优。阶段一已落地：管理端资料库（TXT / MD 归一化 → 切块 → 向量落库、状态流转与手动停止）、检索核心（BM25 / TS_RANK + 向量 + RRF + 上下文裁剪）、检索调试台、管理端 10 个接口与「知识库」页面；首版只支持 TXT / MD（归一化按扩展名分发留扩展点，PDF / DOCX 后置，见 [RAG与知识库设计](./RAG与知识库设计.md)）。Phase 0（AI-00 / 01 / 02 / 03 / 07）与阶段 A（AI-16 / 18 / 14）、阶段 D 的 AI-21 与 AI-08 已完成；2026-12-18 补齐 H5 底部导航 AI 入口与订单摘要上下文注入（受控上下文，非 Function Calling 工具）。2026-12-21 补齐知识库状态机 / 处理编排 / 任务调度 / 清洗步骤 / 模型与切块入参校验单测（AI 模块 136 个测试通过）；收敛知识库配置：切块参数文档级保存 + `chunk-config` 接口，检索调优迁入 `yy_meta`（`AI_KNOWLEDGE_RETRIEVE`，仅平台默认层可写，读取走 `MetaClient#getDefault` 并校验回落默认值），yml 仅留运行参数并修正上传文件校验异常类型（`ClientFaultException` → 400）。工具调用（商品事实 / 订单工具化）归入阶段 C。
**最后更新**：2026-12-21

---

## 一、定位与判断基准

### 1.1 用户定性

本项目没有真实运营团队，不套用「运营提效 30%」这类叙事。实际涉及三类角色：

| 角色 | 他们实际要什么 | 决定的功能约束 |
| --- | --- | --- |
| **维护者** | 一套能长期演进、出问题能定位的 AI 能力 | 每一步都要有可见证据：账本、开关、降级痕迹 |
| **新接入者（访客 / 贡献者）** | 拉下来能不能跑通；设计判断是否成立 | 无 Key 也必须能启动，且失败要体面、可指引 |
| **业务使用者（买家 / 运营）** | 买家想「少翻页就搞清楚买不买、我的订单到哪了」；运营想「少改稿、能维护政策资料」 | 用户端闭环到「得到可信答案」，管理端闭环到「保存 / 发布 / 检索可用」 |

由此导出四条不可妥协的约束：

1. **不通电也要有交代**：没有密钥时服务照样启动，AI 功能不可用但明确告知「未配置」，不返回伪造内容。
2. **可解释**：每次调用都能回答「谁、用哪个模型、花了多少钱、为什么降级」；回答里的断言能追到来源。
3. **可恢复**：AI 出任何问题，商品浏览、下单、秒杀的主流程不受影响 —— **AI 永远是旁路**。
4. **不越权、不越界**：AI 只读当前商品与**登录用户自己的订单**；不承诺价格、库存、发货时间、疗效、绝对化排名；写操作（地址等）本期不做，后续阶段必须「先展示、再确认、后执行」。

**主线定稿（2026-12-13）**：主线是**商城登录用户的 AI 助理**——一个用户多个会话、单会话多轮、商品作为每次提问的可选上下文；管理端管模型、润色商品描述、上传检索资料；AI 先通过应用内只读工具查商品与本人订单，工具稳定后再开放为 MCP。

### 1.2 判断基准（任何新增能力先过三条）

1. **无 Key 不崩、不伪造**：访客 clone 后能启动，AI 功能明确提示「未配置」并给出配置路径，不返回假内容；真实效果靠 README 录屏与评测报告证明。
2. **咬住已有闭环**：只做商城商品 / 政策 / 本人订单相关的 AI，不做通用聊天，不碰交易链路。
3. **每层对应一个后端工程问题**：成本、并发、权限、归属、检索溯源、上下文成本，至少能讲清一个。

---

## 二、边界

### 2.1 本期范围

| 项 | 结论 | 说明 |
| --- | --- | --- |
| 主线 | **商城 AI 助理**（C 端登录用户） | 多会话、多轮、商品可选上下文、回答带来源 |
| C 端准入 | **必须登录** | 匿名使用与防刷整体后置 |
| 回答方式 | **用户端 SSE 流式，管理端 JSON 同步** | 对话体验优先，用户端首字即显；管理端数据量小，JSON 足够 |
| 管理端 | 管模型 + 润色商品描述 + 上传检索资料 | 治理与内容维护是控制面，不是业务数量目标 |
| 只读工具 | **当前商品事实 + 登录用户本人订单** | 订单严格按用户归属，字段最小化 |
| 知识资料库 | **管理端上传平台政策资料** | 首版仅 TXT / MD（PDF / DOCX 后置，归一化按扩展名分发留扩展点），解析→切块→写 PostgreSQL（pgvector 向量列）→溯源；RAG 定稿 PostgreSQL + pgvector，不引额外向量库 / 不新增中间件 |
| 用量 | **默认保留成本调用记录作为账本** | 复杂额度、多智能体编排后置 |

### 2.2 明确不做（不要顺手加）

| 不做 | 理由 | 重新考虑的条件 |
| --- | --- | --- |
| C 端下单 / 支付 / 购物车 / 售后流程 | 与 AI 目标无关，且会拖垮「脚手架 + 最小闭环」定位 | 不重新考虑 |
| AI 代下单、代领券、**代改地址**等写操作 | 涉及资金与账户安全，责任无法界定；后续阶段按「先展示待执行内容→用户确认→后端执行」另做 | 见阶段 E |
| 匿名使用 | 必须登录才有「我的订单」和会话归属 | 有真实开放需求时再评估 |
| 用户画像 / 行为推断（AI-22，本期移除） | 会话摘要已覆盖「记得住」，画像的隐私与跨服务成本不值 | 有明确个性化需求时再评估 |
| 跨商品比较（本期移除） | 会引入多商品上下文归因与边界问题；消息只携带一个可选 `productId` | 有真实对比导购场景时 |
| 管理端流式 | 管理端数据量小，一律 JSON 同步 | 不重新考虑 |
| 反馈 badcase / 管理端会话回放 | 后置：先把主线跑通 | 上线有真实流量后 |
| 复杂额度（三层）/ 多智能体编排 | 后置：本期只保留超时 + 明确错误码这一层 | 对外放量或出现多 Agent 协作时 |
| 通用闲聊 / 非本商城商品问答 / 图片视频语音生成 / 微调私有化部署 | 无业务落点，幻觉、合规、成本风险都不可控 | 不重新考虑 |
| 把 AI 调用放进下单 / 秒杀主链路 | 延迟与可用性不可控，交易链路不允许被 AI 拖累 | 不重新考虑（红线） |
| 用模拟数据充当演示结果 | 假结果会被一试就穿 | 演示用真实 Key，测试才用 Mock |

---

## 三、功能全景与阶段

### 3.1 功能状态总表

> `A–E` 是**执行阶段**，`P0` 是已完成的治理底座。功能号 `F*` 与工程任务 `AI-xx` 的映射见第八章。

| 阶段 | 功能 | 主要角色 | 入口 | 工程任务 | 状态 |
| -- | -- | -- | -- | -- | -- |
| P0 | F0-1 AI 提供商配置 | 管理员 | 管理端 / 系统 / AI 配置 | AI-07 | 已完成 |
| P0 | F0-2 场景路由（额度后置） | 管理员 | 同上 | AI-01 / AI-04 | 路由已完成；额度后置 |
| P0 | F0-3 用量与成本账本 | 管理员 | 管理端 / 系统 / AI 用量 | AI-03 / AI-06 | 数据与页面已完成（2026-12-25「AI 运行观测 → 用量统计」） |
| P0 | F0-4 未配置引导 | 管理员 / 访客 | AI 入口置灰 + 配置页引导 | AI-02 | 已完成 |
| P0 | F0-5 调用明细查询 | 管理员 / 排查者 | 管理端 / 系统 / AI 调用记录 | AI-03 | 已完成（2026-12-25「AI 运行观测 → 调用账本」只读页 + 详情） |
| **A** | F-A1 商城 AI 助理入口 | 买家（已登录） | 商品详情页 + 首页 + 底部导航 + 我的 | AI-18 | 已完成（2026-12-18 入口齐：底部导航「AI 助理」Tab、首页按钮 / 横幅、商品详情页「问问 AI」、我的页入口；未登录可访问 `/ai` 页面并引导登录、登录后才能发消息；AI 不可用时在 `/ai` 页面内提示，入口不隐藏） |
| **A** | F-A2 会话与消息（新建 / 续聊 / 历史列表 / 删除） | 买家（已登录） | 助理面板 | AI-16 | 后端 + H5 会话页与入口已接（`/ai` 路由） |
| **A** | F-A3 商品上下文带入（按消息携带 `productId`） | 买家（已登录） | 商品详情页 | AI-16 / AI-18 | 已完成（后端按消息落 `productId`；商品事实注入待阶段 C） |
| **A** | F-A4 流式回答（SSE，仅用户端） | 买家（已登录） | 对话内打字机输出 | AI-14 | 已完成（2026-12-13） |
| **B** | F-B1 平台政策资料库（上传 / 详情 / 列表 / 状态 / 停止 / 重解析 / 重新处理 / 重新向量化 / 删除） | 管理员 | 管理端 / 系统 / 知识库 | AI-11 | 阶段一已完成（2026-12-21 验收：TXT / MD 归一化、切块、向量落库、状态流转与页面齐全） |
| **B** | F-B2 文档检索与回答溯源 | 买家 | 回答内来源标记 | AI-11 | 阶段一检索核心 + 检索调试台已完成；阶段二对话接入待开始 |
| **B** | F-B3 无依据兜底（不虚构） | 买家 | 回答内引导 | AI-11 | 阶段二待开始（依赖检索接入） |
| **C** | F-C1 商品事实只读工具 | 买家 | 对话内（无感） | AI-12 | 未开始 |
| **C** | F-C2 我的订单只读工具（仅本人） | 买家 | 对话内（无感） | AI-12 | 部分完成：2026-12-18 先落地受控订单摘要上下文注入（只读、按登录用户过滤、字段白名单）；Function Calling 工具化待接 |
| **D** | F-D1 上下文压缩（摘要 + 滑窗） | 买家 | 对话内（无感） | AI-21 | 已完成（2026-12-16，随 ReactAgent 接入落地） |
| **D** | F-D2 商品描述润色接入（预览 / 应用 / 保存） | 运营 | 管理端商品编辑页 | AI-08 | 已完成（2026-12-14，管理端商品列表编辑弹窗） |
| **E** | F-E1 只读 MCP Server（后置扩展） | 外部 AI 客户端 | 独立端点 | AI-15 | 后置 |
| **E** | F-E2 写操作确认链（地址等，后续阶段） | 买家 | 对话内「待确认卡片」 | AI-23 | 后置 |
| 后置 | F-X1 登录额度与频控 | 买家 / 管理员 | 全站 | AI-17 / AI-04 | 后置 |
| 后置 | F-X2 双向内容安全（完整版） | 系统 / 管理员 | 输入输出两侧 | AI-19 | 基础防线先做，完整版后置 |
| 后置 | F-X3 反馈 badcase | 买家 / 管理员 | 回答下方 + 管理端 | AI-20 | 后置 |
| 已完成（只读） | F-X5 管理端会话回放 / 追踪 | 管理员 | 管理端 / 系统 / AI 会话追踪 | AI-16 | 2026-12-25 已落地「AI 运行观测 → 会话追踪」只读页，聚合消息、检索快照、工具调用与调用账本；人工打分/评测后置 |
| 后置 | F-X6 评测与回归 | 工程侧 | 命令行 / 报告 | AI-13 | 按需 |

> 本期执行顺序严格按 A → B → C → D：**会话地基 → 资料库 RAG → 应用内只读工具 → 压缩与润色接入**；MCP 与写操作（E）在应用内工具稳定后再做。**A、D 已完成；B 阶段一（资料库 + 检索核心 + 调试台）已完成，当前进入 B 阶段二（AI-11 检索接入）。**

### 3.2 各阶段要点

#### 阶段 A · 会话地基与用户端入口（已完成）

**目标**：登录用户在商城里打开 AI 助理，能新建会话、续聊、翻历史、删会话；从商品页进来时带上当前商品作为上下文，从首页进来则普通问答。

- **F-A1 入口**：① 商品详情页价格 / 规格区下方一条可展开的「问问 AI」；② 首页按钮 / 横幅；③ 底部导航「AI 助理」Tab；④ 我的页入口。入口常显：未登录进入 `/ai` 页面内引导登录、登录后才能发消息；AI 可用性由后端 bootstrap 下发，不可用时在 `/ai` 页面内展示「暂不可用」（入口不隐藏，前端不硬编码状态）。验收：商品页入口带 `productId`，其余入口不带；点击 1s 内有反馈。
- **F-A2 会话**：会话只属于创建它的登录用户，接口按登录态取 `userId`（不接客户端传入）；能力含新建（发消息隐式建）、续聊、历史列表（按更新时间倒序）、详情（完整消息流）、删除。**删除会话**时一并删消息、并在事务提交后定向清理 Agent 检查点状态（含摘要）；账本保留非对话元数据（见 3.4）。**不限制会话轮数**（`turn_count` 仅展示）；标题取首条用户消息文本截断（≤200 字），LLM 生成标题后置。
- **F-A3 商品上下文**：会话不绑死商品，**每条消息可选携带 `productId`**，只在该条回答生效；商品页入口带当前 `productId`，首页不带；模型回答只能基于该消息携带的商品事实，不自行切换商品（商品事实工具见阶段 C）。
- **F-A4 流式回答**：`POST /api/ai/conversation/chat/stream` SSE；前端 `fetch` + `ReadableStream` 解析 `event:` / `data:`（`EventSource` 只支持 GET）；账本两段写（`RUNNING` → `SUCCESS` / `PARTIAL` / `FAIL`），客户端停止/断开 SSE 会取消模型生成，已产生内容按 `PARTIAL` 保存半截回答；单轮不做模型降级：首 token 前失败轮次落 `FAIL`（且仅限当前会话最后一轮、非 `SAVE_FAILED`），由 H5 带 `retryTurnId` 重试同一轮（自动模式重算路由、手选模型用户可自行切换、每轮最多 5 次）；首 token 后只发 `event: error` 且保留半截文本（`PARTIAL`，不可重试）；进程被杀留 `RUNNING` 孤儿由定时任务收尾（默认 35 分钟阈值、5 分钟一扫）。

#### 阶段 B · 平台政策资料库与 RAG（阶段一已完成，阶段二待开始）

**目标**：管理端上传平台政策资料（首版 TXT / MD），系统解析、切块、写向量列；用户提问时召回原文片段并带来源，查不到就明说、不虚构。

**推进切分为两段**（三稿修订，详见 [RAG与知识库设计](./RAG与知识库设计.md) 第十一章）：
- **阶段一 · 地基（已完成，2026-12-21 验收）**：资料上传与处理链路（归一化 MD → 切块 → 写 `embedding` 列；词项索引在切片 INSERT SQL 中显式用 `pdb.jieba` 写入）、检索核心（词项 / 向量 / RRF / `selectForContext` 裁剪）、管理端 10 个接口（`upload / list / detail / reprocess / reparse / chunk-config / stop / reembed / delete / debug`，含检索调试台 `POST /api/ai/knowledge/debug`）、知识库页面（资料列表 + 检索调试两个页签；列表支持状态 / stale 筛选、单篇重新向量化、停止、重解析与失败引导）。**不含聊天接入**；验收证据见 [知识库阶段一验收记录](./知识库阶段一验收记录.md)。
- **阶段二 · 检索接入**：LLM 检索规划（意图 / 是否检索 / 改写查询 / 关键词）、片段注入系统提示、回答 `[1]` 引用与 `sources` 结构化、用户端引用卡片渲染、政策无依据兜底。
- **阶段三 · 评测调优**：评测集、阈值 / Top-K 校准，跟随不阻塞阶段二合入。

- **F-B1 资料库（管理端）**：内容为平台政策资料（发货时效、退换规则、秒杀规则、优惠叠加等），**不存实时价格与库存**；管理动作：上传登记、列表（含状态 / 失败码 / 是否需重建）、详情（归一化 MD 预览 + 切片预览）、删除、重新处理、**重新向量化**。上传走现有文件服务 presign/put/confirm（`businessType=ai-policy`）拿 `fileId`，再登记；basics 补 `md` 白名单并新增内部只读 `content` / `meta` 契约，AI 侧校验归属、大小与内容指纹。处理链路（DB 轮询 + 虚拟线程异步，不引 MQ，**不做 PROCESSING 超时收尾，改为每批落进度 `processed_chunks / total_chunks` + 页面手动停止**，**认领数量 = 空闲并发槽位**）：**归一化 Markdown**（`DocumentNormalizer` 按扩展名分发，首版 TXT / MD；PDF / DOCX 后置）→ 按标题分节切块（表格整块不拆）→ embedding（`yy_ai_model_config` 加 `model_type=EMBEDDING` / `embedding_dimension` / `embedding_price_per_1k`，全局只启用一条：写入口加锁校验、读取 `LIMIT 1`，维度锁 1024）→ 单事务替换切片并写 `raw_text` / `chunk_config_hash`（切片 `batchInsert` 的 INSERT SQL 用 `pdb.jieba` 显式计算 `search_vector`）。解析全文存 `raw_text`、切块参数指纹存 `chunk_config_hash`，支撑「换切块参数不回源文件」「换向量模型只重算向量」；重做动作按现状三分支（`reparse_requested=1` 或 `raw_text` 为空 → 回源文件重新解析；`chunk_config_hash` 不一致或无切片 → 用 `raw_text` 重切；否则只重算向量）。状态 `PENDING → PROCESSING → READY / FAILED`，**只有 READY 且 `embedding_model` 与当前启用模型一致的资料进向量检索**（词项通道只要求 READY 且未删除，不按模型过滤）；重处理保留旧 READY，成功才替换、失败恢复旧状态并记 `error_code`；删资料同事务物理删切片；所有状态迁移带 CAS 条件，手动停止后 worker 在下一批 embedding 前中止、不写切片。
- **F-B2 检索与溯源（含阶段一检索调试台）**：**LLM 检索规划**（`KnowledgeQueryPlanner`，场景 `KNOWLEDGE_PLAN`，未配置路由回落 `DEFAULT`）一次输出意图、是否检索、改写查询 `rewrittenQuery` 与词项关键词 `keywords`，输入为当前问题 + 最近 3 条用户提问；规划失败降级为直接检索原始问题并记 `DEGRADED:PLAN_FAILED`。向量通道用 `rewrittenQuery`，词项通道优先用 `keywords`（为空回退 `rewrittenQuery` 的 jieba 分词）；词项通道为双策略（生产由 `retrieve.lexical-strategy` 固定：默认 BM25 = ParadeDB `pg_search`，索引 `content`/`section_path`，`pdb.score` 排序；TS_RANK = INSERT SQL 显式用 `pdb.jieba` 计算 `tsvector` + GIN，`ts_rank_cd` 排序）与向量通道（pgvector `<=>` 精确扫描，阈值 0.35 只卡向量距离）各取 Top 20，Java 侧 RRF（k=60）融合取 Top 8（单资料最多 3 条），片段总预算 3000 字符；片段只在系统提示用 `<reference>` 包裹临时注入，不写 Agent 状态与聊天表。回答带 `[1]` 引用，SSE `sources` 与消息表统一为结构化 `KnowledgeSourceVO`（含 `sectionPath`）。不自研索引、不做 cross-encoder 重排（后续有资源再加重排）、首版不做邻块扩展。**检索调试台**（管理端「知识库 → 检索调试」页签）：输入一个词、选词项/向量/混合，并可临时切换词项策略（BM25 / TS_RANK）对比，直接看各路命中、RRF 名次与耗时——地基阶段即可验证检索效果，不必等接完聊天链路。
- **F-B3 无依据兜底**：意图为政策但检索为空（或查询 embedding 失败降级仅词项后仍为空）→ 本轮不注入片段，系统提示要求政策类问题只回复固定「没查到」文案，**禁止用模型常识补全参数、政策、时效**；意图为订单 / 商品 / 闲聊时不注入政策规则，正常回答，不会被误拦。
- **验收**：传 TXT / MD 处理完 READY 且能检索原文；空文件 / 乱码文件 FAILED 且不进检索；重复内容拒绝；删资料后检索不到，重新处理失败保留旧 READY、成功后恢复；四类断言 100% 带来源；问资料里没有的规格得到「未提供该信息」且无虚构数值；同义问法与多轮追问也能召回；注入片段不被执行。阶段二接入前须在检索调试台完成阶段一验收（见设计文档 10.3 第 1–11 条）。

#### 阶段 C · 应用内只读工具（部分开始：订单摘要上下文已接，工具化未做）

**目标**：让模型通过 Spring AI 工具调用查真实的结构化事实（当前商品事实 + 登录用户本人订单）；越权被拒，敏感字段不外泄。

- **F-C1 商品事实查询工具**：按消息 `productId` 查名称、卖点、参数、规格、类目、库存状态、活动配置等；只读；商品上下文必须由消息携带的 `productId` 决定，模型不能自行换商品；不返回无关内部字段。
- **F-C2 我的订单查询工具（仅本人）**：订单服务侧新增供 AI SDK 使用的内部契约（`OrderFeignClient` / `InternalOrderController`，路径对齐 `/internal/orders` 短路径、不加 `@Permission`，隔离靠网关不路由 `/internal/**`）；`userId` 由 AI 服务从登录态解析后显式透传，订单服务侧用 `WHERE user_id = ?` 做归属过滤，查不到 / 不属本人订单号明确回「查不到」并记审计。**响应字段白名单**：订单 ID、状态 / 状态文案、商品（ID / 名称 / 规格 / 数量）、金额（实付）、创建 / 支付时间；**DTO 层面就不定义收货地址、电话、支付流水号**。工具超时不拖垮整个回答（注明「部分信息未取到」并给详情页 / 订单页跳转）。**2026-12-18 实现进度**：先以「每轮受控上下文注入」落地订单摘要（`listByUser` 内部接口 + `OrderSummaryDTO` 白名单 + `OrderContextProvider` 格式化），未暴露 userId 给模型；Function Calling 工具与商品事实工具统一在阶段 C 接入。
- **验收**：模型正确选工具并引用返回值；查本人订单正确、查他人订单被拒并记审计；响应 JSON 检索不到地址 / 电话 / 支付流水号；工具超时回答仍可用；越权调用 0 通过。

#### 阶段 D · 上下文压缩与商品描述润色接入（已完成）

- **F-D1 上下文压缩**：三段式上下文（不做向量记忆）：① 系统提示 + 当前商品锚点（`productId`，永不被压缩）；② 状态级摘要 `SystemMessage`（写入 ReactAgent 检查点，不存会话表）；③ 最近 K 条原文（默认 K=6，按整轮对齐）。累计估算 token 达**模型级阈值**时把较早对话并入摘要；摘要保留首条提问、摘要与最近 K 条完整问答；**摘要失败保持原历史不压缩**，对话继续；摘要复用会话所选模型（usage 计入本轮账本），不单独设场景路由。商品锚点不允许被摘要丢掉；压缩只影响发给模型的内容，不影响用户可见历史。
- **F-D2 商品描述润色接入**：管理端商品编辑页描述框旁「AI 润色」→ 直调 `POST /api/ai/text/polish`（H5 → 网关，不经商品服务转发）→ 结果先进预览抽屉（可填润色要求、结果可编辑 / 重生成）→「应用」写回表单 →「保存」才落库；失败保留原文并给可重试提示。

#### 阶段 E · MCP 与写操作（后置）

> 在**应用内只读工具稳定后**再做，不占用本期 A–D 的时间。

- **F-E1 只读 MCP Server**：把已稳定的应用内只读能力（商品事实、本人订单）以 MCP 形式对外暴露，是工具能力的扩展出口，不是本期交付；MCP 端沿用同样归属约束与字段最小化。
- **F-E2 写操作确认链（地址等）**：**AI 生成待执行内容 → 用户检查并明确确认 → 后端执行**，三步缺一不可，AI 不得自行提交；涉及资金 / 账户的动作另行评估，本期一律不做。

### 3.3 关键流程与状态

**会话状态**

| 状态 | 触发 | 系统行为 | 用户可见 |
| -- | -- | -- | -- |
| 空闲 | 打开助理 | 展示欢迎语 / 预置问题 + 免责声明 | 输入框可用 |
| 生成中 | 提交消息 | SSE 流式输出，来源占位随片下发 | 逐字出现，可中断 |
| 已答 | 返回结束 | 挂来源、写调用记录 | 结论 + 依据 |
| 无答案 | 检索为空 / 置信低 | 给跳转出口 | 「没查到」+ 出口 |
| 不可用 | 未配置 / provider 全失败 | 入口保留，`/ai` 内按 bootstrap 展示不可用态 | 进入 `/ai` 看到「暂不可用」提示，不能发消息 |

**资料处理状态**：`PENDING`（已上传待解析）→ `PROCESSING`（解析 / 切块 / embedding）→ `READY`（可检索）或 `FAILED`（不进检索，可重新处理）；删除资料 → 同事务删除切块（含向量列）→ 不可检索。

**失败与重试**：会话请求 → 模型在首段输出前失败（超时 / 5xx / 限流等）→ 恢复 Agent 状态、轮次落 `FAIL` 并返回业务错误文案，由用户在 H5 重试同一轮（`retryTurnId`，仅当前会话最后一轮、非 `SAVE_FAILED`，自动模式重新解析路由，每轮最多 5 次）；不做自动降级 / 切换备用模型。**已吐字后中断不回退**（只落半截回答并记 `PARTIAL`，不可重试，避免用户看到两段回答）。每次调用都写账本并按实际执行提供商 / 模型结算；**任何情况下不返回伪造答案**。当前响应没有 `degraded` 字段。

### 3.4 风险红线、权限与默认约定

**风险与红线**

| 风险 | 具体表现 | 处理 |
| -- | -- | -- |
| 幻觉 | 编造参数、发货时间、优惠力度 | 四类断言必须溯源；溯源失败改写为「以页面 / 规则为准」 |
| 价格 / 承诺 | 回答被当作报价或承诺 | 不报实时价、不承诺到货时间、不承诺「一定能退」；固定免责声明 |
| 越权查订单 | 借工具查他人订单 | 订单归属在订单服务侧按登录态校验；AI 不信任客户端 userId；越权记审计 |
| 隐私泄露 | 工具返回地址 / 电话 / 支付流水号 | 订单返回字段最小化，明确排除这三类字段 |
| Prompt 注入 | 套系统提示、套他人数据 | 输入侧拦截 + 工具层权限隔离 + 系统提示不落任何响应 |
| 会话串味 | 跨用户看到 / 删掉他人会话 | 会话归属按登录态，接口不接客户端 userId |
| 成本失控 | 长会话 token 线性涨 / 单账号刷量 | 上下文压缩 + 账本；额度与频控后置，A–D 只保留超时与错误码 |
| 依赖故障 | 模型挂了导致详情页异常 | 入口保留但 `/ai` 内提示不可用；商品浏览 / 购买路径零影响（红线） |

**权限**

| 端 | 身份 | 能力 | 备注 |
| -- | -- | -- | -- |
| C 端 | 登录买家（本期唯一准入） | 会话 CRUD + 多轮问答 + 商品 / 本人订单只读工具 | 会话与订单都按登录态归属 |
| C 端 | 匿名（后置） | 不开放 | — |
| 管理端 | 运营 | 商品描述润色（预览 / 应用 / 保存） | 润色结果不自动发布 |
| 管理端 | 管理员 | 模型配置、场景路由、资料库维护 | 不受业务额度限制 |

原则：**能改配置的人不能用配置去越权查数据**；用户侧身份一律取登录态，不取请求参数。

**默认约定与账本**

- 用户端 **SSE 流式回答**（首字可感知）；管理端 **JSON 同步**（数据量小，无需流式）。
- 默认保留成本调用记录作为用量账本（F0-3），所有阶段共用它做验证与成本核算。
- **删除会话**：并入 3.2 F-A2 口径（删消息、`yy_ai_turn`、`yy_ai_tool_call` + 事务提交后清理 Agent 检查点状态，含摘要；账本只保留非对话元数据并按 `conversation_id` 抹掉账本正文）。
- **消息正文**：聊天记录**存原文**（不受调用日志开关影响）；只有**调用账本**的正文受 `youyu.ai.call-log.content-enabled` 控制，默认不存、开启后按长度截断。含手机号 / 地址等敏感字段不进上下文摘要。
- **面向用户的文案**：走 `I18N.msg(key)` + `XxxI18nKey` 常量，中英文两份。

**度量口径**

基线未知，先定口径与采集方式，不承诺提升幅度。

| 指标 | 定义 | 采集 | 初始门槛（可调） |
| -- | -- | -- | -- |
| 入口点击率 | 打开助理 UV / 商城 UV | 前端埋点 | 先测基线 |
| 会话解决率 | 无重复追问、无「没查到」终态的会话占比 | 会话日志 | ≥ 60% |
| 来源覆盖率 | 含四类断言的回答中带来源的比例 | 后置校验 | 100%（硬指标） |
| 无依据虚构率 | 检索为空仍给出参数的回答占比 | 评测脚本 | 0（硬指标） |
| 越权 / 泄露率 | 查他人订单或返回敏感字段的次数 | 审计 + 评测 | 0（硬指标） |
| 单会话成本 | C 端场景总成本 / 会话数 | 调用账本 | 先记实际值，超过 0.03 元 / 会话再优化 |
| P95 首字延迟 | 首个 token 到达时间 95 分位 | 指标埋点 | < 1.5s（SSE） |

### 3.5 待确认（留到落地时）

1. 政策资料首版由谁提供、需要提供哪些条目（发货 / 退换 / 秒杀 / 优惠）——没有资料则 B 阶段检索类问题全部落到「没查到」。

> 已定（2026-12-18）：C 端入口形态为底部导航「AI 助理」Tab + 首页按钮 / 横幅 + 商品详情页「问问 AI」+ 我的页入口；摘要触发阈值与保留条数已改为模型级数据库配置（`yy_ai_model_config`）。

---

## 四、现状（代码核对）

| 项 | 现状 | 影响 |
| --- | --- | --- |
| 调用方 | 无任何服务依赖 AI（`youyu-ai-api` / `youyu-ai-sdk` 模块保留作契约骨架，但内部 Feign 提供方已删，全仓库也没有调用方）；前端经网关 `/api/ai/**` 直调 | AI 是孤岛；润色与会话均由 H5 / 管理端直调 |
| 调用记录 | `yy_ai_call_record` / `yy_ai_usage_stats` 已建表并有写入：`AiTextApplicationService` 与 `AiChatApplicationService` 每次调用落账（成功失败都记，流式两段写），知识库 embedding 经 `KnowledgeEmbeddingAdapter` 落账（`call_type=embedding`，`KNOWLEDGE_INGEST` / `KNOWLEDGE_QUERY`，失败也保留已消耗 token），`AiUsageStatsTask` 定时重算聚合（多实例用 Redis 锁抢占） | 成本与效果可度量，是各阶段的验证依据 |
| Token 计量 | 取模型返回的真实 `Usage`（prompt / completion），`estimateTokens()` 已删除；成本按「分/千 token」整数微元计 | 成本账准，可做配额与报价 |
| 默认模型 | `ProviderCatalog` 只认 DB 中 `is_default=1` 的那一个；仅一个可用时它就是默认；多个启用却没设默认直接报配置错误；写入口拦住「默认必须启用」「默认不能直接停用/取消默认」（先切默认） | 已消除「取 Map 第一个」的不确定性 |
| 配置机制 | `yy_ai_provider_config` / `yy_ai_scene_route` / `yy_ai_model_config` 落库，`ProviderCatalog` + `SceneRouteCatalog` + `ModelCatalog` 内存快照，变更走框架 CacheSync 广播（`ai` / `config`，Redis Stream 可靠投递）触发重建 | 启动不需要 key，改配置不重启；模型级上下文与摘要参数按模型维护 |
| 能力面 | 一次性文本（polish / generate）+ C 端流式会话（ReactAgent 执行，状态级摘要压缩 + 模型级配置，SSE，订单摘要受控注入）；**知识库阶段一已落地**（资料库、归一化切块、向量落库、BM25 / TS_RANK + 向量 + RRF 检索核心、检索调试台）；**聊天链路尚未接入 RAG，尚无 Function Calling 工具与 MCP** | 阶段一知识库已验收，下一步 AI-11 阶段二检索接入（意图路由 / 片段注入 / sources 溯源 / 用户端引用渲染），设计见 [RAG与知识库设计](./RAG与知识库设计.md) |
| 订单内部契约 | `OrderFeignClient` 已有 `countUnfinishedByProduct` 与 `listByUser`（按 userId 最近订单摘要，字段白名单、2s 读超时）；`InternalOrderController` 无 `@Permission`，靠网关不路由 `/internal/**` 隔离 + 入参校验 | AI 会话按登录态 userId 拉摘要作上下文；后续工具化仍沿用同一契约 |
| 数据源 | 与主库同库 `youyu_db`（`application-dev.yml`）；`youyu_ai` 库已废弃 | 单库运维，AI 表可与业务表关联 |
| 密钥 | dev 仍是本地明文（个人项目、仅本机）；API Key 落库为密文 | 开源前需把 dev 密码改环境变量 |

---

## 五、密钥与配置方案（已落地）

> 库表字段、管理端接口与配置操作见 [AI服务说明](./AI服务说明.md) 第五、六章；此处只记录方案结论与理由。

### 5.1 结论：DB 是唯一事实源，配置中心退出 provider 配置

`base_url` / `api_key` / `model` / 单价 / 启停 / 场景路由 / 模型级上下文与摘要参数，**全部落 DB**，由管理端页面维护。配置中心只保留一件事：注入根密钥与数据库连接。

| 层级 | 来源 | 职责 | 优先级 |
| --- | --- | --- | --- |
| **唯一事实源** | **DB `yy_ai_provider_config`（+ `yy_ai_scene_route` / `yy_ai_model_config`）** | provider 的全部运行参数 | **唯一来源，无 YAML / 环境变量覆盖** |

两者都没有（或全部禁用）时，AI 接口返回 `AI_NOT_CONFIGURED`，界面展示「去配置」引导；**不存在自动降级到模拟结果的路径**。

### 5.2 为什么 provider 配置该在 DB，而不是配置中心

**它是业务数据，不是运行参数。** 配置中心能做的只有「下发一段文本」，而 provider 配置需要的是：CRUD、启停、全局唯一默认、按场景路由、单价与额度、软删除、变更审计、版本对比。用 Nacos 实现等于在 YAML 里手写一个配置管理后台，还得自己补约束和审计。

**改 key 是运营动作。** 换模型、换额度、临时禁用某家，不该走「改配置 → 推 dataId → 等刷新」的链路。页面点一下 + 连通性测试，才是这个场景的正确交互。

**安全上 DB 反而更干净。** 项目已有 `@EncryptedField`（落库密文）、`@Permission`、操作日志三件套；Nacos 的 dataId 权限粒度粗、容易被整份导出或被打进配置快照，明文躺在里面的暴露面更大。

**开源可用性。** 访客不装 Nacos 也能进管理端配一个 key 就用起来；反过来则必须先把 Nacos 跑起来。

### 5.3 配置中心只剩一个职责：注入根密钥

`youyu.crypto.master-key` **必须来自环境变量**，不能和密文放同一个库 —— 否则拖库时密文和钥匙一起被拿走，加密等于没加。同理，DB 连接串走 `common-db.yaml` / 环境变量。除此之外，AI 服务不再从 Nacos 读任何 provider 配置。

### 5.4 启动期依赖（已落地）

改造前是**启动期就把 Client 建好了**：`AiClientConfig#chatClients()` 是 `@Bean`，从 `youyu.ai.providers` 读配置装配 `Map<String, ChatClient>`，要求「启动时就有 key」，与「key 在 DB」直接冲突。现已按下面四条改完（`AiClientConfig` / `AiProvidersConfig` 已删除）：

1. **`ProviderCatalog` 持有配置快照**：Caffeine 懒加载（首次访问回源 DB → 过滤不可用项 → 缓存 `Snapshot`），没有 `@PostConstruct`；广播或管理端写后调 `refresh()` 失效，下次访问重新回源；TTL 只是兜底。客户端不在这里构建，由 `AiChatClientRegistry` 按 `provider_code + config_version` 缓存，版本没变就复用（避免每次刷新都新建连接池）。
2. **中和官方 starter 的自动配置**：`spring.ai.model.*` 全为 `none`，官方不再抢 `ChatModel` Bean，也不会在启动时索要 key。
3. **表空可启动，但不伪造**：`init-ai.sql` 只建结构，**不 seed 任何可用 provider**；表空时服务正常启动，AI 接口返回 `AI_NOT_CONFIGURED`，文案由 `messages*.properties` 提供。测试用 `MockChatModel` 放在 `src/test`，生产 jar 里检索不到。
4. **代价与补偿**：启动时多一次全表查询（毫秒级）；管理端「测试连通性」天然完成预热；DB 不可用时 AI 不可用，但 AI 服务本来就依赖 DB 记账，不算新增故障点。

### 5.5 生效机制（已落地）

1. 管理端保存 → 写库（`api_key` 加密）→ `config_version + 1`。
2. 调 `CacheSyncPublisher.publishCacheClean("ai", "config", "ai:config")` 发一条缓存同步消息；框架的 CacheSync 消费者（Redis Stream + 消费者组 + ACK/重试）投递到本服务，`ProviderCatalog`、`ModelCatalog` 与 `SceneRouteCatalog` 各自实现 `CacheCleanHandler`，收到后失效自己的 Caffeine 快照（下次访问回源）；客户端由 `AiChatClientRegistry` 按版本惰性重建，未变的 provider 不重建。
3. 不再自建 Redis 发布订阅、不再有 60s 轮询兜底——可靠性由 CacheSync 组件负责；也不针对 Redis 宕机做额外降级，Redis 挂了业务整体不可用，AI 不是特例。
4. 本机实测（2026-12-13；12-16 新增 `ModelCatalog`）：启动日志可见 `CacheCleanHandler`（`providerCatalogImpl` / `sceneRouteCatalogImpl` / `modelCatalogImpl`，`ai:config`）；`XADD cache:sync:stream` 发一条 `__type=ai __subType=config` → 日志同一秒出现「收到缓存同步消息 [ai:config]」并完成三个快照重载。目标「10 秒内生效、不重启」达成。

### 5.6 安全红线

- 密钥只加密落库，任何读接口不得回显明文；列表只给掩码 + `hasApiKey` 布尔。
- 主密钥 `youyu.crypto.master-key` 只能经环境变量注入，**禁止与密文同库、禁止提交仓库**。
- 配置读写接口必须挂 `@Permission`（权限码如 `ai:provider:update`），写操作走操作日志。
- 密钥禁止出现在日志、异常堆栈、测试桩响应、前端 sourcemap 中；异常信息统一脱敏。
- 连通性测试只发 `max_tokens=1` 的最小请求，避免被当成免费额度刷。

---

## 六、任务清单（AI-xx）

### Phase 0 · 地基（已完成，本期不投入）

#### [x] AI-00 清理与基线
- **目标**：把现状里的事实性坑填平，给出可对比的起点。
- **改动**：`application-dev.yml` 密码改环境变量 + 本地覆盖；移除 `youyu.ai.providers` / `spring.ai.dashscope` 两套配置，官方 starter 用 `spring.ai.model.chat=none` 中和；`init-ai.sql` 只建结构不 seed；README 增加「无 Key 时的行为」。
- **验收**：`grep` 不到明文密码；不配 key 能启动且返回 `AI_NOT_CONFIGURED`；不再有两个 `ChatModel` Bean 竞争。
- **依赖**：无 · **预估**：0.5–1 人日
- **完成情况（2026-12-13）**：`AiClientConfig` / `AiProvidersConfig` 已删除；`youyu.ai.providers` 段移除；`init-ai.sql` 重写为 4 张表且不 seed（后续扩到提供商 / 场景路由 / 模型配置 / 调用记录 / 使用统计 / 会话 / 消息 / Graph 检查点）；表空启动 + `AI_NOT_CONFIGURED` 已实测（`code=400001`，中文文案来自 `messages_zh_CN.properties`）。dev 数据库密码按决定保留明文（仅本机）。

#### [x] AI-01 提供商注册表与场景路由（懒加载）
- **目标**：消灭「取 Map 第一个」和「启动期就要 key」，模型选择可配置、可解释。
- **改动**：`ProviderCatalog`（内存快照 + 原子替换）；`SceneRoutePolicy`（纯规则）；`AiChatClientRegistry`（按 `config_version` 缓存 ChatClient）；默认 provider 取 DB `is_default`。
- **验收**：表空 → 启动成功、调用返回 `AI_NOT_CONFIGURED`；场景未命中 → DEFAULT；修改配置后旧实例不再被取用。
- **依赖**：AI-00 · **预估**：1.5–2 人日
- **完成情况（2026-12-13）**：`ProviderCatalog`（Caffeine 懒加载快照 + 广播失效）、`SceneRouteCatalog`、`SceneRoutePolicy`（场景 → DEFAULT → 默认提供商三级回落）、`SpringAiChatGateway` + `ChatClientFactory` / `OpenAiChatClientFactory`。刷新走框架 CacheSync 广播（`type=ai` / `subType=config`）。分层归位：业务代码从 `infrastructure/external/adapter` 迁到 `application/service`，`ProviderRegistry` / `SceneRouter` 收敛为 `domain/service` 的 `ProviderCatalog` / `SceneRouteCatalog` / `SceneRoutePolicy` + `external/adapter/chat`；入参校验走 `@CheckForm` + `Form`，文案键集中在 `youyu-ai-api` 的 `AiI18nKey`。一个偏离原描述的细节：**启动不预热**，首次调用才回源 DB。
  **2026-12-14 简化**：`ChatClientFactory` / `OpenAiChatClientFactory` / `SpringAiChatGateway` / `ChatGateway` / `ChatRequest` / `ChatResult` / `StreamChunk` 合并为 `AiChatClientRegistry`（建客户端 + 缓存 + ping 三件事一处做完）；中间几层只是在翻译 Spring AI 已有的类型。`AiI18nKey` 与润色 / 生成 DTO 定在 `youyu-ai-api`（同日一度迁到 impl 后回迁，api / sdk 模块保留作契约骨架）。
  **2026-12-16 扩展**：新增 `ModelCatalog`（模型级上下文与摘要策略）。

#### [x] AI-02 Mock ChatModel（仅测试作用域）
- **目标**：单测不花钱、不依赖网络、能注入故障；不进入生产装配。
- **验收**：`mvn test` 全程无网络无 Key；打出的 jar 中检索不到 `MockChatModel`。
- **依赖**：AI-01 · **预估**：1 人日
- **完成情况（2026-12-13）**：`src/test/java/com/youyu/ai/support/MockChatModel.java` 实现 `call` / `stream` 并记录最后一次 `Prompt`；单测全绿；`jar tf` 确认生产包中没有 `MockChatModel`。故障注入（超时 / 异常 / 限流）尚未做，等需要重试链时一起补。

#### [x] AI-03 真实用量与成本账
- **目标**：从「字符数估算」变成「真实 token + 可核对成本」；**本期作为账本继续保留**。
- **改动**：取 `ChatResponse.getMetadata().getUsage()`；落 `yy_ai_call_record`；`yy_ai_usage_stats` 定时先删后插聚合；成本整数微元。
- **验收**：单测成本零误差；真实调用后库里 token 与模型一致；按天查总量与金额一致。
- **依赖**：AI-01、AI-07 · **预估**：2 人日
- **完成情况（2026-12-13）**：表结构与代码全落地；单价「分/千 token」，`cost_micros = (prompt×输入单价 + completion×输出单价)×10`；实测 token / 成本与模型返回一致；打包版本兼容已通过（okio-jvm 抬到 3.16.4 解决 `NoSuchMethodError: Okio.socket`）。流式路径后续在 AI-14 改为两段写。

#### [x] AI-07 管理端「AI 提供商配置」页面（2026-12-13 完成）
- **目标**：把配置方案落地成可点的界面。
- **验收**：新增 provider 10 秒内生效；全表 `api_key` 密文；无权限 403；每次修改有操作日志；页面看不到明文 key。
- **依赖**：AI-01、AI-02 · **预估**：3–4 人日（前端占一半）
- **完成情况（2026-12-13）**：后端 `/ai/provider` 七端点 + `/ai/scene-route` 四端点，权限码 `ai:provider:*` / `ai:route:*`；写路径统一「落库 → CacheSync 广播 → 操作日志」；前端「平台运营 → AI 模型配置」（`platform/aiProvider/index.vue`），菜单 id 160–168 进 `init-auth.sql`；本地 + 假 OpenAI 端点全链路实跑通过。**2026-12-16/17 扩展**：同页新增「模型配置」页签与 `/ai/model/*` 四端点；补齐默认提供商规则（默认必须启用、不可直接停用/取消默认）、字段长度校验、连通性测试固定文案与短 key 掩码；页面联动锁定当前默认提供商的启用/默认开关。

---

### Phase A · 会话地基与用户端入口（AI-16 / AI-18）

> 对应产品 F-A1 / F-A2 / F-A3 / F-A4。会话只归属用户，`productId` 按消息携带；**用户端 SSE 流式、登录必需**（管理端仍 JSON 同步）。

#### [x] AI-16 会话与消息存储（含历史删除）　`2026-12-13 完成`
- **目标**：登录用户能新建会话、续聊、翻历史、删会话；消息可选携带 `productId`，商品上下文按消息生效。
- **改动**：
  - 会话表（`yy_ai_conversation`）：用户、状态、轮数、最后消息时间；消息表（`yy_ai_message`）：会话 ID、角色、内容、来源、`productId`、`reasoning_content`、`token`、耗时、`turn_id`（关联 `yy_ai_turn`）。**会话与消息都带 `user_id`，且以登录态为准，接口不接收客户端传入的 `userId`**。
  - 能力：新建（发消息隐式创建）、续聊、历史列表（按更新时间倒序）、详情（完整消息流）、**删除会话（一并删消息、事务提交后清理 Agent 检查点）**。
  - **正文口径**：聊天消息存**原文**（聊天记录是业务数据，不受「调用日志正文」开关影响）；只有调用账本的 `request_content` / `response_content` 受开关控制，默认不存。
  - **删除账本口径**：删会话时按 `conversation_id` 抹掉账本正文（`clear_content_by_conversation`），账本其余元数据（时间、用户标识、场景、模型、token、成本、耗时、状态、错误码、trace_id）保留供统计。
  - 会话不限制轮数（`turn_count` 仅做展示计数）；轮数用 SQL 原子自增（`turn_count = turn_count + 1`），并发下不丢更新。长会话上下文由模型级摘要压缩控制。
  - 会话标题：取首条用户消息文本截断（≤200 字，`StringUtil.truncate`）；`ChatSendRequest` 没有 title 入参，「LLM 生成标题」后置。
- **验收**：关页再进能接着聊；A 用户拿 B 的会话 ID 查 / 删被拒；删除会话后消息不可查、账本正文被抹掉但统计仍在；默认配置（不记正文）下历史消息内容完整非空。
- **依赖**：AI-01 · **预估**：2 人日
- **明确不做（本期）**：管理端会话回放（F-X5）——复用同两张表，后置再做。

#### [x] AI-18 C 端接口与网关接入（SSE，登录必需）　`2026-12-13 完成`
- **目标**：用户侧可调、权限清晰，管理端不受牵连；商品页带上下文、首页普通问答。
- **改动**：
  - 接口（网关视角 `/api/ai/**`，`StripPrefix=2`，Controller 挂在 `/conversation`）：
    ```
    POST /api/ai/conversation/chat/stream       发送消息（SSE）：{ conversationId?, text, productId?, modelId? }
                                                （conversationId 为空 = 新会话，服务端随首条消息创建，
                                                meta 事件把真实 id 推回；modelId 为空走场景路由兜底，
                                                指定则按该模型配置的提供商/模型/策略执行，停用不可用直接拒绝）
    GET  /api/ai/conversation/list              历史会话列表
    GET  /api/ai/conversation/detail?id=        会话详情（完整消息流）
    POST /api/ai/conversation/delete?id=        删除会话（消息、Agent 检查点、账本正文）
    GET  /api/ai/conversation/bootstrap         入口可用性、预置问题、可选模型
    ```
  - **用户端发消息走 SSE**（F-A4 / AI-14，见下）；管理端接口一律 JSON 同步，不流式。
  - `productId` 来自消息入参（可选）：商品页入口带当前商品，首页入口不带；首版仅把商品 ID 写进系统提示，商品事实由阶段 C 的只读工具注入。
  - **上下文构成（已接入 ReactAgent + 摘要压缩）**：系统提示 + 可选商品锚点 + ReactAgent 检查点内的状态消息；状态消息累计估算 token 达模型阈值时由 `ConversationSummaryHook` 将早期对话压成摘要，保留首条提问与最近几轮；请求级 `context_messages` 作兜底窗口，首个提问与摘要始终保留。
  - SSE 帧的 `data` 由 Jackson 序列化（`JacksonJsonUtil`），不手拼 JSON；业务异常（会话无权 / 同会话忙）透传自身文案，技术异常统一 `ai.unavailable`。
  - **技术债已清（RAG 阶段二）**：`MessageVO.sources` 已改为 `List<KnowledgeSourceVO>`，消息表仍存 JSON 文本，由 `MessageVO.of` 反序列化，前端不再自己 parse。
  - 网关要求登录态、C 端与管理端限流分离；入口可用性由后端下发，前端不硬编码。
- **验收**：未登录调用被拒并页面内引导登录；不可用时 bootstrap 返回不可用、`/ai` 展示不可用态（入口不隐藏）；商品页消息带 `productId`、首页消息不带；SSE 逐片输出且带来源事件（阶段 A 为空列表）。
- **依赖**：AI-16 · **预估**：1.5 人日（会话 CRUD）+ 流式见 AI-14
- **前端状态**：商城 H5 会话页 `youyu-mall/src/views/AiChatView.vue` 与路由 `/ai` 已存在（走 `src/api/ai.js`）；入口已接：底部导航 `TabBar.vue`、首页 `HomeView.vue` 按钮 / 横幅、商品详情页 `ProductDetailView.vue`「问问 AI」、我的页 `ProfileView.vue`。未登录与 AI 不可用均在 `/ai` 页面内展示引导态。

#### [x] AI-14 用户端流式输出（SSE）　`2026-12-13 完成`
> **2026-12-13 调整**：从后置提前到阶段 A——用户端对话必须流式，否则首字等待体验极差；管理端仍 JSON 同步。**不依赖 AI-05 完整降级链**：失败语义由本任务自己定义。

- **目标**：用户端对话首字可感知，讲清「网关缓冲 + 虚拟线程 + 断流」三个坑。
- **改动**：`POST /api/ai/conversation/chat/stream` SSE（`produces=text/event-stream`）；请求线程取 `userId` 后交给虚拟线程（MDC 用 `ContextTaskDecorator` 透传）；前端打字机；来源事件随正文下发。
- **流式比 JSON 多出来的四件事**（是工作量，不是阻碍）：
  1. **计量改成增量**：边转发边累加；厂商在末块回 `usage`（OpenAI `stream_options.include_usage`）就直接用，不回则用片段累加兜底 —— 不需要估。
  2. **调用记录两段写**：开流前插 `RUNNING`，正常结束改 `SUCCESS`；**首 token 之后中断**改 `PARTIAL` 并保留半截回答；**首 token 之前失败**改 `FAIL`。客户端停止/断开 SSE 会取消模型生成，已产生内容按 `PARTIAL` 保存半截回答（不再继续跑完整回答）。
  3. **失败位置分成三种**：首 token 之前 → 轮次落 `FAIL`，H5 可重试同一轮（单轮最多 5 次）；首 token 之后 → 只发 `event: error`，客户端保留半截文本（`PARTIAL`，不可重试）；进程被杀 → 没人写终态，靠 `AiStreamReaperTask` 把卡在 `RUNNING` 的记录收掉（只结算账本，不清理检查点）。
  4. **重试只在首 token 之前有意义**：吐过字再重试会让用户看到两段回答。
  - **多调用账本**：每个实际模型调用按事实记一条 `call_type=chat` 记录，失败调用保留 `FAIL` + 真实 errorCode 与已产生 usage，摘要调用单独记 `call_type=summary`，不再用首条记录覆盖整轮状态。
  - **孤儿收尾**：默认阈值 35 分钟（= SSE 超时 30 分钟 + 5 分钟缓冲），每 5 分钟扫一次；阈值必须大于 SSE 超时，否则正常长回答会被误判。配置项 `youyu.ai.stream.orphan-timeout-ms` / `reap-interval-ms` / `reap-initial-delay-ms`。
  - **同会话互斥（2026-12-17 补）**：同一会话已有生成时再发 / 删除返回 `AI_CONVERSATION_BUSY`（多实例用 `RedisUtil.attemptInWatchdogLock`，watchdog 续期，删除覆盖到事务提交之后）。
- **验收**：真实模型下首字可感知地快于整段返回；已吐字后断流落 `PARTIAL` 且历史保留半截；未吐字失败落 `FAIL`；进程 kill 后孤儿记录被收掉；网关不缓冲整包。
- **测试**：`AiChatApplicationServiceTest` 覆盖归属拒绝、同会话互斥、事件序列、正文非空落库、账本两段写、断流 PARTIAL；`ReactAgentConversationAdapterTest` 覆盖多轮状态、摘要压缩与首段输出前失败的状态恢复；知识库阶段一新增 `AiKnowledgeApplicationServiceTest`（上传校验与去重、状态守卫、重新向量化筛选、详情分页截断、删除事务、调试台校验与 VO 映射）、`AiKnowledgeIngestServiceTest`（三分支重做、停止中止、失败恢复、CAS 回滚）、`AiKnowledgeIngestTaskTest`（槽位认领与归还）、`KnowledgeUploadRequestTest` / `KnowledgeChunkConfigRequestTest`（切块入参校验）、`TextCleanStepTest`（7 个清洗步骤）与 `KnowledgePipelineTest` / `KnowledgeRetrieverTest` / `KnowledgeEmbeddingAdapterTest`（纯逻辑、检索配置读取、降级、拆半重试）。

---

### Phase B · 资料库管理与 RAG（AI-11）

> 对应产品 F-B1 / F-B2 / F-B3。知识库收敛为**管理端上传平台政策资料**（首版 TXT / MD；PDF / DOCX 后置），不再自动同步商品数据；商品事实走阶段 C 的只读工具。

#### [ ] AI-11 平台政策资料库与 RAG（阶段一已完成 2026-12-21；阶段二检索接入待实施）
> **设计定稿（2026-12-19，四稿）**：见 [RAG与知识库设计](./RAG与知识库设计.md)（所有分叉已拍板）。PostgreSQL 19 + pgvector，同库同事务；`vector(1024)` 锁维度；**首版精确余弦扫描、不建 HNSW**；向量模型放 `yy_ai_model_config`（`model_type=EMBEDDING`，全局只启用一条：写入口加锁校验、读取 `LIMIT 1`，切模型后旧资料待重新向量化）；**首版只支持 TXT / MD**，归一化按扩展名分发留扩展点（`DocumentNormalizer`），PDF / DOCX 后置；解析全文与切块参数指纹留库（随成功事务写）；**LLM 检索规划**决定本轮是否检索与改写查询 / 关键词；异步用 DB 轮询 + 虚拟线程（不引 MQ，认领数量 = 空闲槽位）；阈值只卡向量距离（RRF 不设阈值）；`KNOWLEDGE_INGEST` / `KNOWLEDGE_QUERY` 为账本场景常量，不进 `AiScene` 枚举。

- **目标**：管理端上传政策资料 → 解析 → 切块 → embedding；用户提问召回原文并溯源，查不到就明说、不虚构。
- **改动**：
  - **模型配置** `yy_ai_model_config` 加 `model_type`（`CHAT` / `EMBEDDING`）、`embedding_dimension`（必须 1024）、`embedding_price_per_1k`；EMBEDDING 全局只允许启用一条（写入口加锁校验，读取 `LIMIT 1`），管理端「模型配置」页签加类型与字段分流；`ModelCatalog` 聊天路径只认 CHAT。
  - **资料表** `yy_ai_knowledge_doc`：`title / file_name / file_id / file_ext / file_size / content_hash / status / chunk_count / error_code / effective_at / embedding_model / raw_text / chunk_config_hash` + 审计与逻辑删除；未删除资料按 `content_hash` 唯一（重复上传拒绝）；状态 `PENDING → PROCESSING → READY / FAILED`。
  - **切块表** `yy_ai_knowledge_chunk`：`doc_id / chunk_index / title / section_path / content / search_vector(pdb.jieba 在 INSERT SQL 中显式计算写入) / embedding vector(1024)`；唯一键 `(doc_id, chunk_index)`，切片物理删除；GIN 索引走 `TS_RANK` 策略，ParadeDB BM25 索引走 `content`/`section_path`（两种策略都依赖 `pg_search` 的 `pdb.jieba`），首版不建向量索引；邻块由 `(doc_id, chunk_index±1)` 推导，不加列；`search_vector` 来源 = `section_path + 正文`。
  - **来源与上传**：前端复用文件服务 presign/put/confirm（`businessType=ai-policy`）拿 `fileId`，再调登记接口；basics 补 `md` 白名单与 `FileTypeDetector`（`text/markdown` + 文本校验），在 `FileFeignClient` 增加 `/internal/file/meta`、`/internal/file/content` 两个内部只读契约；AI 启动类 `@EnableFeignClients` 加 `FileFeignClient`；AI 侧用 `owned` 校验归属、算 SHA-256 去重。
  - **处理链路**：`AiKnowledgeIngestTask` 每 5 秒按**空闲并发槽位** `FOR UPDATE SKIP LOCKED` 认领 PENDING → 虚拟线程**归一化 Markdown**（首版 `DocumentNormalizer` 按扩展名分发：TXT / MD；PDF / DOCX 后置，不引 PDFBox / POI；清洗规则拆 `TextCleanStep` + `TextCleanPipeline`，围栏内保持原样）→ `MarkdownChunker` 按标题分节切块（表格整块不拆，跨片重复表头，代码围栏内 `#` 不当标题）→ 批量 embedding（`KnowledgeEmbeddingAdapter`：重试、400/413/422 拆半、维度校验，账本 `KNOWLEDGE_INGEST`）→ 单事务替换切片（`batchInsert` 的 INSERT SQL 用 `pdb.jieba` 显式计算 `search_vector`，不使用触发器）、写 `raw_text` / `chunk_config_hash` 并置 READY；每批 embedding 前回调 `KnowledgeIngestProgress` 查状态并落 `processed_chunks / total_chunks`，页面手动停止后下一批前退出（不做 PROCESSING 超时收尾）；状态迁移全部带 CAS 条件；重处理保留旧 READY；换切块参数读 `raw_text` 重切、换向量模型只读 `chunk.content` 重算、`raw_text` 为空或 `reparse_requested=1` 回源文件重解析；`TOO_LONG`（> `max-doc-chars`）在 embedding 前拦截。
  - **检索**：`KnowledgeRetriever`（阶段一检索核心，调试台共用）：词项（配置固定策略：默认 BM25 = ParadeDB `pg_search` + `pdb.jieba`；或 TS_RANK = INSERT SQL 显式用 `pdb.jieba` 计算的 `tsvector` + GIN + `ts_rank_cd`）与向量（精确扫描 `<=>`，余弦距离 ≤ 0.35）各 Top 20 → RRF(k=60) → Top 8（单资料最多 3 条），片段总预算 3000 字符；查询 embedding 用 5s 独立超时客户端，超时 / 失败 / 未配置降级仅词项。
  - **回答与溯源（阶段二）**：检索在 `AiChatApplicationService` 完成，片段以 `<reference section-path>` 注入本轮系统提示（不写 Agent 状态 / 聊天表），`ConversationAgent` 端口不变；SSE `sources` 与消息表统一用结构化 `KnowledgeSourceVO`，`MessageVO.sources` 从 String 改列表。
  - **兜底（阶段二）**：意图为政策但无片段 → 只回固定「没查到」文案；意图为订单 / 商品 / 闲聊 → 不注入政策规则，正常回答。
  - **管理端**：`/api/ai/knowledge/{upload,list,detail,reprocess,reparse,chunk-config,stop,reembed,delete,debug}` + 权限码 `ai:knowledge:{view,create,update,delete}` + 操作日志 + 「平台运营 → 知识库」页面（资料列表 + 检索调试两个页签；列表展示进度 / 失败原因 / stale，支持状态与 stale 筛选、单篇重新向量化、停止与重解析）。
- **验收**：见 RAG 与知识库设计第十章（Recall@8 ≥ 85%、抽检引用全对、资料外虚构 0、拒答 ≥ 95%、注入 100% 拦截、检索 SQL+RRF P95 < 100ms、检索总耗时 P95 < 800ms）。
- **依赖**：AI-03（成本）、basics 文件服务（`md` 白名单 + `FileFeignClient` 加 `meta` / `content` + AI 启动类注册 `FileFeignClient`）、`yy_ai_knowledge_doc` / `yy_ai_knowledge_chunk` 建表、`yy_ai_call_record.call_type` 注释（加 `embedding`）——**不引 PDFBox / POI**；`KNOWLEDGE_INGEST` / `KNOWLEDGE_QUERY` 用知识库常量，不进 `AiScene` 枚举 · **预估**：按**阶段一 地基**（资料库 + 向量落库 + 检索核心 + 检索调试台）→ **阶段二 检索接入**（LLM 检索规划 / 注入 / 溯源 / 用户端引用渲染）→ **阶段三 评测调优**推进；详见 [RAG与知识库设计](./RAG与知识库设计.md) 第十一章

---

### Phase C · 应用内只读工具（AI-12）

> 对应产品 F-C1 / F-C2。用 Spring AI 工具调用查结构化事实：当前商品 + **登录用户本人订单**。工具先应用内稳定，MCP 后置（AI-15）。

#### [ ] AI-12 只读工具调用 + 本人订单 SDK 契约
- **目标**：模型查真实数据、答案有据；订单严格按本人归属、字段最小化；越权被拒。
- **改动**：
  - **工具白名单**（查商品事实 / 查本人订单），全部只读；工具入参校验 + 调用方身份透传；禁止拼接 SQL；单次对话工具调用次数上限；可单独启停。
  - **商品事实工具**：按消息 `productId` 查名称 / 卖点 / 参数 / 规格 / 类目 / 库存状态 / 活动配置；商品上下文由消息携带的 `productId` 决定，模型不能自行换商品。
  - **本人订单工具 + 订单服务 SDK 契约**（沿用已有 `listByUser` 契约，按需扩展）：
    - 2026-12-18 已建 `OrderFeignClient#listByUser(userId, limit)` → `InternalOrderController`（`/internal/orders/listByUser`，**不加 `@Permission`**，隔离靠网关不路由 `/internal/**`），按登录态 `userId` 返回最近订单摘要（`OrderSummaryDTO` 字段白名单：订单 ID / 商品 / 数量 / 实付 / 状态 / 时间；DTO 层不定义地址、电话、支付流水号）。工具化复用它，或按业务键 / 分页 / 状态过滤再扩展契约（路径对齐 `/internal/orders`）。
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
- **改动（已实施）**：① 系统提示 + 商品锚点 `productId`（永不压缩）；② 状态级摘要 `SystemMessage`（模型级阈值触发，保留首条提问 + 摘要 + 最近 K 条完整问答，写回 PostgreSQL 检查点（graphcheckpoint），不存会话表）；③ 请求级 `context_messages` 兜底窗口。
- **规则**：压缩只影响发给模型的内容，不影响用户可见消息；**摘要失败保持原历史不压缩，对话继续**；摘要调用复用会话所选模型（累加 usage 入账），不再单独设置 `SUMMARIZE` 场景路由。
- **验收**：长会话（20 轮以上）仍能回答「刚才那件商品的尺寸」；摘要失败时对话不中断。
- **依赖**：AI-16 · **状态**：已随 ReactAgent 接入实现（`ConversationSummaryHook` + `SummarizationHook`）

#### [x] AI-08 商品描述润色接入（预览 / 应用 / 保存）　`2026-12-14 完成`
> **2026-12-13 调整**：从「文案生成闭环 / RAG 语料生产」改为「把润色接进商品编辑页」。政策资料库（AI-11）不再依赖商品文案语料。
> **2026-12-14 调整**：不再经商品服务转发，直接 H5 → 网关 → `POST /api/ai/text/polish`。

- **目标**：运营在商品编辑页触发润色，结果先预览、再应用、最后保存；AI 产出不自动落库。
- **改动**：前端直调 `/api/ai/text/polish`（无需新 AI 能力，也不需要商品服务加接口）；商品编辑页加「AI 润色」按钮 → 预览抽屉（可编辑 / 重生成）→「应用」写回表单 →「保存」才落库；失败保留原文并给可重试提示。
- **完成情况（2026-12-14）**：管理端商品列表编辑弹窗已接「AI 润色」按钮 → 润色抽屉（可填润色要求、结果可编辑）→「应用」写回商品描述表单，保存仍走商品保存接口（`youyu-admin/src/views/product/list/index.vue` + `src/api/ai.ts`）。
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

## 七、排序理由与依赖

```
Phase 0 地基（已完成）：AI-00 → AI-01 → AI-02 → AI-07
                               ↘ AI-03（账本，本期继续保留）

本期主线：
  A 会话地基  AI-16 → AI-18 → AI-14（SSE，用户端流式）　✅ 2026-12-13 后端完成；2026-12-18 H5 会话页 + 全部入口（底部导航 / 首页 / 商品页 / 我的页）已接
  B 资料库RAG AI-11（依赖 AI-03 账本 + 现有文件上传；阶段一 ✅ 2026-12-21 资料库 + 检索核心 + 调试台，阶段二 检索接入当前）
  C 只读工具  AI-12（依赖 AI-16 身份/会话 + 订单 SDK 契约）
  D 压缩润色  AI-21（✅ 随 ReactAgent 接入落地）、AI-08（✅ 2026-12-14 管理端商品编辑页接入）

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

## 八、产品功能 ↔ 工程任务映射

| 产品功能 | 工程任务 | 说明 |
| -- | -- | -- |
| F0-1 / F0-2 | AI-07 / AI-01 | 配置页、注册表、场景路由（已完成） |
| F0-3 / F0-5 | AI-03 / AI-06 | 成本账本与明细；指标为压缩版（4 个 Metric，不做面板） |
| F0-4 | AI-02 | 未配置引导；Mock 归位测试（已完成） |
| F-A1 / F-A3 | AI-18 | C 端入口、bootstrap、网关登录态 |
| F-A4 | AI-14 | SSE 流式（用户端；失败语义自定，不依赖 AI-05） |
| F-A2 | AI-16 | 会话 / 消息存储、新建 / 续聊 / 历史列表 / 详情 / 删除 |
| F-B1 / F-B2 / F-B3 | AI-11 | 资料库管理、解析切块索引、检索溯源、无答案兜底 |
| F-C1 / F-C2 | AI-12 | 只读工具白名单 + 本人订单 SDK 契约（订单服务侧校验归属） |
| F-D1 | AI-21 | 上下文压缩（摘要 + 滑窗 + 商品锚点） |
| F-D2 | AI-08 | 润色接口接入商品编辑页（预览 / 应用 / 保存） |
| F-E1 | AI-15 | 只读 MCP Server（后置，依赖工具稳定） |
| F-E2 | AI-23 | 写操作确认链（后续阶段） |
| F-X1 | AI-17 / AI-04 | 登录额度与频控（后置） |
| F-X2 | AI-19 | 双向内容安全（基础防线先做，完整版后置） |
| F-X3 | AI-20 | 反馈 badcase（后置） |
| F-X5 | AI-16 | 管理端会话回放（后置，复用会话 / 消息表） |
| F-X6 | AI-13 | 评测脚本（按需） |

---

## 九、开源发布前检查

- [ ] 无任何明文密钥 / 密码 / 内网地址进仓库
- [ ] 无 Key 可启动，AI 功能给出明确「未配置」提示；README 首屏放录屏 + 「5 分钟配通」接入指引
- [ ] LICENSE 与英文摘要
- [ ] 演示 GIF 里包含一次**真实** AI 调用（用真实 Key 录制，注意遮挡 Key）
- [ ] README 贴评测表：准确率 / P95 / 单次成本 / 无依据虚构率 / 越权泄露率

---

## 相关文档

- [AI服务说明](./AI服务说明.md) — 能力、接口、配置、启动与排错
- [RAG与知识库设计](./RAG与知识库设计.md) — 平台政策知识库、向量库选型与实施步骤（Phase B 定稿设计）
- [模块结构](./模块结构.md) — 目录树、DDD 分层、ReactAgent 与摘要压缩实现
- [技术选型](./技术选型.md) — 版本矩阵与选型理由
- [SpringAI官方装配笔记](./SpringAI官方装配笔记.md) — 官方 yml / 多 provider 装配语义（仅参考）
- [文件上传](../../框架组件/文件上传.md)（资料上传复用的现有能力） · [权限鉴权使用指南](../../框架组件/权限鉴权使用指南.md) · [指标埋点规范](../../规范/指标埋点规范.md) · [权限模型与授权规则](../../规范/权限模型与授权规则.md)
