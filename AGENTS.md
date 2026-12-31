# YouYu - Agent 指南

> 本文件是 AI 助手的入口路由器。根据你要做的事情，按需跳转到对应文档，无需一次性读完所有细节。

## 项目身份

基于 Spring Boot 4 + Spring Cloud 2025 + Java 25 的微服务脚手架项目（内置秒杀场景演示）。

| 属性 | 值 |
|------|-----|
| 语言 / 框架 | Java 25 + Spring Boot 4 + Spring Cloud 2025 |
| 注册 & 配置 | Nacos |
| 缓存 | Redis（Redisson） |
| 消息队列 | RocketMQ |
| 数据库 | PostgreSQL 19 + pgvector + MyBatis-Plus |
| 构建工具 | Maven |

## 全局约束（始终加载）

- **Java 25**：低版本无法编译
- **编译范围**：改了哪个模块就编译哪个模块（`mvn -pl youyu-<svc>/youyu-<svc>-impl test-compile`），
  不要在每次小改后跑全量 `mvn clean install -DskipTests`（一次 7~8 分钟）；
  全量编译只用于**多服务同时改**、**common / framework / starter 签名变了**、或合并前验证。详见 `docs/规范/测试规范.md` §二
- **服务间调用**：通过 Feign + SDK，禁止直接依赖其他服务的 impl 模块
- **API 模块纯净**：`*-api` 只能依赖 youyu-common。跨服务共享的数据契约（`UserInfo` / `UserType` 等）放 common 的 `com.youyu.common.context`，不放 framework；唯一例外是 `auth-api` 为 `PermissionCodeResolver` 声明 `jakarta.servlet-api`（provided，不传递）
- **循环依赖**：严禁模块间循环依赖
- **复用优先，禁止手搓**：框架组件 / 已有注解 / 项目工具类能做的，不许自己写一套。
  动手前先查 [`docs/速查/场景到组件映射.md`](docs/速查/场景到组件映射.md)（按场景）和 [`docs/速查/公共工具类清单.md`](docs/速查/公共工具类清单.md)（按类名），
  都没有才自己写；通用能力（预计 ≥2 个调用点）先说明再抽到 common / framework，不私藏在业务模块
- **Lombok + MapStruct**：不要手动修改 annotationProcessorPaths 顺序
- **无历史包袱**：个人项目、尚未上线。不需要考虑存量数据/存量环境兼容/历史数据表的修改ddl。不写兼容性分支、不写“旧版本曾经…”式叙述、不在 SQL 里附存量升级脚本；发现问题直接改到当前最优形态，文档只描述现状
- **AI 编码纪律**（详见 `docs/规范/AI开发规范.md`）：
  - 校验只在信任边界（Controller / MQ / 定时任务 / 回调）做一次，Service 不重复判空，domain 只守业务不变量
  - 只有「资金 / 库存 / 权益不一致」的核心链路才上 MQ / 补偿，普通跨服务调用失败就抛
  - Controller 不写 try-catch：参数不合法走 `AssertParam`（→ 400），业务规则违反走 `AssertBusiness`（→ 200 + 业务码）；裸 `IllegalArgumentException` 是编程错误，落 500。不写推测性防御，确实要加并发 / 安全防护，先说清风险与代价
  - 写之前先搜仓库（已有组件 / 等价实现优先复用，派生值不当独立入参）；只改需求涉及的行，不顺手重构、不留临时文件
  - 异常里**只带 i18n key，不带译文**（`ClientFaultException.of(key)`），文案在**异常构造时**按当前 Locale 渲染一次（`ErrorCode#message` → `I18N.resolve`），出口直接写 `getMessage()`；技术异常不国际化（响应是固定 500 文案，message 只进日志）
  - 面向用户的文案走 `I18N.msg(key)` + `XxxI18nKey` 常量，不写中文字面量；英文、中文两份文案都要加。常量放本服务 `*-api/constant`（api 层 DTO 也要用），文案放 `*-impl` 的 `messages*.properties`；只有 gateway / framework 共用的才留 `BaseI18nKey` + `base.properties`（详见 `docs/规范/国际化规范.md`）

## 模块架构速览

```
基础设施: youyu-common → youyu-framework → youyu-starter
公共服务: youyu-basics（file + notification）
网关:     youyu-gateway
业务服务: youyu-auth / youyu-user / youyu-product / youyu-order / youyu-seckill / youyu-ai
前端:     youyu-web/youyu-admin（Vue 3 + Vite + Element Plus + Pinia）
```

每个业务服务：`*-api` → `*-impl` → `*-bootstrap` → `*-sdk`

## 按任务导航

| 你要做什么 | 读什么 |
|------------|--------|
| 📚 **不确定该读哪篇** | `docs/README.md`（全量索引；所有文档都在这里登记） |
| 🧠 **了解项目全貌** | `docs/架构/项目知识库总览.md` |
| 🏗️ **启动 / 运行项目** | `docs/agents/AGENTS-启动运维.md` |
| ✍️ **编写 / 修改代码** | `docs/agents/AGENTS-编码速查.md` + `docs/规范/开发规范.md` |
| 🚦 **抛异常 / 写断言 / HTTP 状态该定几** | `docs/框架组件/异常处理.md`（使用指南）；维护出口 / Gateway / 指标时看 `docs/框架组件/异常处理实现.md` |
| 🌏 **写异常文案 / 提示语** | `docs/规范/国际化规范.md`（key 命名、常量类位置、中英文两份文案） |
| 🖊️ **写接口文档描述（@Tag/@Operation/javadoc）** | `docs/规范/SpringDoc使用指南.md`（therapi 已接入：DTO 优先 javadoc，@Schema 按需；Controller 必配 @Tag/@Operation；排错清单） |
| 🧰 **要写某个功能，先看有没有现成组件（MQ / 幂等 / 权限 / 商户隔离 / 导出 / 加密 / 分页…）** | `docs/速查/场景到组件映射.md`（**按场景查，有现成的不许手搓**） |
| 🧰 **找现成的工具类（判空 / 集合 / 日期 / JSON / 金额）** | `docs/速查/公共工具类清单.md`（**写之前先扫，别重复实现**） |
| 🤖 **AI 写代码 / 约束 AI 行为** | `docs/规范/AI开发规范.md`（校验边界、过度设计、try-catch、复用优先） |
| 🧪 **写 / 改测试** | `docs/规范/测试规范.md`（默认不启动服务，先看改动分级） |
| 🗄️ **建表 / 改表** | `docs/规范/数据库设计规范.md` |
| ⚙️ **加配置 / 用 Redis** | `docs/规范/配置规范.md` + `docs/规范/Redis使用规范.md` |
| 🧰 **查有哪些项目技能** | `node docs/agents/scripts/list-skills.mjs`（`--check` 校验，`--markdown` 出目录表）；改动后按类型跑：`i18n-check`（改文案/国际化资源）、`db-init-check`（改 DDL）、`new-service`（新增服务）、`optimize-imports`（改 Java 后整理 import）、`test-runner`（跑测试）、`pre-commit-check`（提交前） |
| 🔌 **配置 MCP（dbx / java-class-analyzer）** | `docs/agents/mcp/`（`README.md` 参数说明 + `mcp.json.example` 模板，模板不是复制即用，按 README 填参） |
| 🏛️ **理解 DDD 分层** | `docs/架构/DDD分层.md` |
| 🧱 **理解模块职责** | `docs/架构/模块职责划分.md` |
| 📦 **想用框架能力，但不知道有没有** | `docs/README.md` 的「框架组件」表（20 余篇，标注了「业务入口 / 技术实现」） |
| 🔐 **文件上传 / 下载 / 短链** | `docs/框架组件/文件上传.md` |
| 💾 **文件导出（CSV / 同步 / 异步）** | `docs/框架组件/文件导出.md` |
| 🧩 **列表回填关联字段 / 避免 N+1** | `docs/框架组件/关联字段批量填充.md` |
| 🔒 **并发更新 / 乐观锁 / 状态条件更新** | `docs/框架组件/乐观锁与条件更新.md`（四种工具选型、哪些表加 `@Version`、`updateChecked`、409001 冲突） |
| 🔧 **加一个零散配置项（客服电话等 JSON 配置）/ 平台默认值回落** | `docs/框架组件/通用配置.md`（作用域 `-1` 默认 / `0` 自营 / `>0` 商户、三态回落） |
| 🧵 **动态线程池 / 运行时调参** | `docs/框架组件/动态线程池.md` |
| 🔑 **敏感配置加密（生成密文）** | `docs/框架组件/配置中心加密.md` |
| 🔒 **强制改密 / 密码历史 / 登录日志 / 在线用户** | `docs/服务文档/认证授权服务/登录安全与在线用户.md` |
| 📱 **手机验证码登录（仅 `loginType=PHONE` 用；密码登录不需要验证码）/ 三层限流 / Mock 网关** | `docs/服务文档/认证授权服务/认证授权.md`（2.12） |
| 🖊️ **接口签名 / 验签 / 时钟偏差** | `docs/框架组件/接口签名与请求摘要.md` |
| 🔐 **数据库字段加密（落库密文）** | `docs/框架组件/数据库字段加密.md` |
| 🛡️ **给接口加鉴权** | `docs/框架组件/权限鉴权使用指南.md` |
| 🧱 **商户数据隔离 / 租户表 / 跨商户查询 / 逻辑删除 / 异步写入** | `docs/框架组件/商户隔离使用指南.md`（上下文 API 选型、行为对照、豁免、常见坑） |
| 🔐 **权限分配 / 防提权规则** | `docs/规范/权限模型与授权规则.md` |
| 🧭 **新增菜单 / 菜单该挂哪个目录、怎么起名** | `docs/服务文档/认证授权服务/角色权限菜单.md`（信息架构规则：按业务域切一级目录、前缀表达数据范围、层级门槛） |
| 🔒 **安全红线（必读约束）** | `docs/规范/安全规范.md` |
| 🚀 **上线前安全检查** | `docs/规范/上线安全基线.md` |
| 🚀 **上 K8s / 优雅停机 / 滚动发布** | `docs/部署文档/K8s部署与优雅停机.md`（停机时间线、preStop、宽限期预算、探针、滚动策略） |
| 📈 **起 Prometheus + Grafana / 看秒杀大盘** | `docs/框架组件/监控与Grafana大盘.md` |
| 📊 **加指标 / 改指标名 / 选指标类型** | `docs/规范/指标埋点规范.md`（类型选型、命名 tag 规则、指标字典） |
| 🧩 **新增服务 / 模块** | [新服务10分钟接入指南](docs/架构/新服务10分钟接入指南.md)（最短路径）+ `docs/规范/新增模块检查清单.md`（全量检查） |
| 🏢 **组织架构数据模型** | `docs/服务文档/用户服务/组织架构数据模型.md` |
| 🖥️ **改管理后台 / C 端前端** | `docs/规范/前端开发规范.md`（编码约定）+ `docs/前端文档/管理后台/管理后台说明.md`（接口与功能） |
| 🪵 **打日志 / 写日志文案** | `docs/规范/日志规范.md`（级别、内容、脱敏、禁止项） |
| 🧭 **做架构取舍 / 写 ADR** | `docs/adr/README.md`（何时写、模板、编号规则） |
| 🗂️ **不了解 agents 目录有什么** | `docs/agents/README.md`（agent 资产总览与阅读顺序） |
| 🔍 **Code Review** | `docs/规范/代码审查.md`（判定口径、变更分级、证据要求、清单） |
| 📝 **提交代码 / 写提交说明** | `docs/规范/Git提交规范.md`（type/scope、提交粒度、提交前检查） |
| ✅ **提交前检查（脚本）** | `node docs/agents/skills/pre-commit-check/scripts/check.mjs`（三个静态校验并行 + `-T` 并行编译 + 前端 type-check；`--incremental` 跳过 clean） |
| ⚡ **跑测试太慢 / 要并行跑测试** | `node docs/agents/skills/test-runner/scripts/test.mjs`（模块级并行 + `--changed` 只跑改动模块，见 `docs/规范/测试规范.md` §二） |
| 🧹 **改完 Java 整理 import / 检查导包** | `node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --write <本次改动文件>`（只对改动/新增文件跑，别全仓 `--write`；`--check` 用于门禁，规则由根 `.editorconfig` 的 import 布局与阈值 5 驱动，见 `docs/agents/skills/optimize-imports/SKILL.md`） |
| 🐛 **排查问题** | `docs/最佳实践/最佳实践与常见问题.md` |
| ⚡ **快速查代码片段** | `docs/速查/快速参考手册.md` |
| 📋 **查看待办** | `docs/待办清单.md` |
| 🗂️ **AI 项目记忆规范 / 历史踩坑索引** | `docs/agents/memory/MEMORY.md`（记忆索引 + 写入约定；维护流程见同目录 README.md） |
| 🧠 **把值得复用的对话结论记进 memsearch 记忆** | `docs/agents/skills/memory-capture/SKILL.md`（仅 Trae / 豆包等无自动采集插件的宿主用；用 `scripts/capture.mjs` 追加 `<项目>/.memsearch/memory/YYYY-MM-DD.md` 并增量 `memsearch index --collection`） |

> 上面只列高频入口。**框架能力共 20 余篇**，本表不可能列全 ——
> 表里没写到不等于没有，先去 `docs/README.md` 的「框架组件」表按关键词找。

## 可携带资产（换 AI 工具时看这里）

> 本项目**不绑定任何 AI 工具**。入口只有本文件（`AGENTS.md` —— 由 Linux 基金会 Agentic AI
> Foundation 托管的开放约定，Codex / Copilot / Cursor / opencode / WorkBuddy 等主流工具都读它），
> 其余资产都放在工具无关的位置，换工具时不需要重写规则。
> 少数工具仍只认自己的入口文件（如 Claude Code 的 `CLAUDE.md`），用到时加一个 3 行薄壳指过来即可，
> **不要**因此把规则复制第二份。

| 要搬什么 | 在哪 | 怎么用 |
|----------|------|--------|
| 项目约束 + 文档路由 | `AGENTS.md`（本文件） | 工具打开仓库即读，无需配置 |
| MCP 定义 | `docs/agents/mcp/`（`mcp.json.example` 模板 + `README.md` 参数说明） | `cp` 到仓库根 `mcp.json` 后按 README 填参；各工具读取位置不同，按该工具文档放 |
| 项目级技能 | `docs/agents/skills/` | 放 `<name>/SKILL.md`；`node docs/agents/scripts/list-skills.mjs --check` 校验；换工具整目录复制（离线可用） |
| 全部文档 | `docs/`，索引 `docs/README.md` | 随仓库走，不用搬 |

> 根 `mcp.json` 不入库（已 gitignore），本机值只写在那里。有凭据的 server 用 `${ENV_NAME}` 占位，
> 真实值走环境变量 —— 别把 key 写进任何提交的文件。
> 只有一棵树：`docs/`。不再另建 `.ai/` 之类的目录，同一份内容放两处必然有一处过期。

## 维护本文件

- 新增 / 重命名 `docs/` 下的文档 → 必须在 `docs/README.md` 登记；
  如果是**框架能力或安全能力**，同时在本文件「按任务导航」补一行
- 新增 MCP server → 改 `docs/agents/mcp/mcp.json.example`（唯一配置模板）+ 同目录 `README.md` 清单表各补一行
  （本机路径只写根 `mcp.json`，那个不进库）
- 新增项目级技能 → 放 `docs/agents/skills/<name>/SKILL.md`，并在本文件提一句；
  改完跑 `node docs/agents/scripts/list-skills.mjs --check`（frontmatter 的 `name` 必须等于目录名）
- AI 项目记忆统一放 `docs/agents/memory/`：**先在 MEMORY.md 索引表登记，再建主题小文件**
  （「什么时候读」必须具体到场景）；同一事实只保留一处，稳定结论抽进 `docs/规范/` /
  `docs/框架组件/` 后留索引行。完整写入约定见 `docs/agents/memory/MEMORY.md`，
  定期维护流程见同目录 README.md；**不要写进 `.workbuddy/`**（WorkBuddy 应用自管的本地目录，不入库）
- **只维护 `docs/` 一棵树**：规则进 `docs/规范/`、指南进 `docs/框架组件/`、agent 资产进 `docs/agents/`；
  不要再开 `.ai/` 之类的第二棵树，同内容两处必然有一处过期
- 教训：曾有 11 篇框架组件文档（含配置加密、文件上传、接口签名）从未进过索引，
  结果从任何入口都找不到，「能力存在但读不到」比没有更糟。路由表宁可多一行
