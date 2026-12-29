# AI 助手文档总览（agents）

> 这里放**给 AI 助手用的**资产：入口速查、工具配置、技能、记忆。
> 项目总入口是根目录 `AGENTS.md`（先读它）；全量文档索引是 [docs/README.md](../README.md)。

## 目录有什么

| 文件 / 目录 | 给谁看 | 内容 |
|---|---|---|
| [AGENTS-启动运维.md](./AGENTS-启动运维.md) | AI | 启动服务、跑依赖、环境变量、配置加密、常见坑 |
| [AGENTS-编码速查.md](./AGENTS-编码速查.md) | AI | 写代码时的关键约束与高频模板（DDD 分层、异常、工具类、现成组件） |
| [mcp/](./mcp/README.md) | AI / 人 | MCP 配置模板与参数说明（dbx / java-class-analyzer） |
| [skills/](./skills/) | AI | 项目级技能（检查 / 测试 / 脚手架脚本），目录用 `node docs/agents/scripts/list-skills.mjs` 查看 |
| [memory/](./memory/MEMORY.md) | AI | 跨会话项目记忆：索引 + 写入约定；维护流程见 [README.md](./memory/README.md) |
| [scripts/](./scripts/list-skills.mjs) | AI / 人 | 列出 / 校验项目技能 |

## 按任务看什么

| 阶段 | 读什么 |
|---|---|
| 刚进项目 | 根 `AGENTS.md` → [项目知识库总览](../架构/项目知识库总览.md) |
| 写代码前 | 本目录 [AGENTS-编码速查.md](./AGENTS-编码速查.md) + [场景到组件映射表](../速查/场景到组件映射.md) |
| 写代码的取舍 / AI 纪律 | [AI开发规范](../规范/AI开发规范.md) |
| 启动 / 排查环境 | [AGENTS-启动运维.md](./AGENTS-启动运维.md) |
| 跑测试 | [测试规范](../规范/测试规范.md) + 技能 `test-runner` |
| 改完 Java 整理 import | 技能 `optimize-imports`（`node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --write <改动文件>`，只对改动文件跑） |
| 提交前 | `node docs/agents/skills/pre-commit-check/scripts/check.mjs` |
| 记一条跨会话结论 | [memory/MEMORY.md](./memory/MEMORY.md) 的写入约定 |
| 配 MCP | [mcp/README.md](./mcp/README.md) |

## 规则：给 AI 的资产只维护这一套

- 文档只放 `docs/` 一棵树，不要另建 `.ai/` 之类的目录
- 新增 / 重命名文档 → 在 [docs/README.md](../README.md) 登记；框架 / 安全能力还要在根 `AGENTS.md`「按任务导航」补一行
- 同一事实只留一处：稳定结论抽进 `docs/规范/` 或 `docs/框架组件/`，记忆里只留索引行
