# Git 提交规范

> 目标：提交历史能直接回答「改了什么、为什么改、影响哪里、怎么验证」。
> 格式采用 Conventional Commits 的轻量变体，摘要使用中文。
>
> 相关文档：[代码审查](./代码审查.md)（提交说明 / MR 描述骨架）、[测试规范](./测试规范.md)（验证证据）。

## 一、当前仓库现状

抽查 `2026-11-26` ~ `2026-12-02` 的 18 条提交，全部已经是：

```text
<type>(<scope>): <中文摘要>
```

类型以 `feat` / `refactor` / `docs` 为主，scope 按模块或业务域划分，例如
`feat(auth)`、`refactor(ddd)`、`feat(mq-compensation)`、`docs(project)`。
说明团队已经形成事实上的约定，本文把它固化成可执行规则，避免后续提交自由发挥。

## 二、提交格式

### 2.1 标准格式

```text
<type>(<scope>): <subject>

<body>

<footer>
```

- `type`：必填，见 §三
- `scope`：代码提交必填；纯 `docs` / `chore` 可省略，见 §四
- `subject`：必填，中文，动词开头，说明「这次提交做了什么」
- `body`：多文件、有行为变化、需要解释原因时必填，见 §五
- `footer`：破坏性变更、关联事项时填写，见 §六

### 2.2 标题硬规则

- 标题整行不超过 **72 个显示宽度**（中文按 2 计）；中文摘要建议控制在 **20~30 字**
- `type` / `scope` 使用小写英文；`scope` 用短横线连接，例如 `mq-compensation`
- 冒号后空一格，再写中文摘要
- 摘要**不加句号**，不用「修改一下」「更新代码」「fix bug」这类无信息量的表述
- 摘要用动词开头：`新增` / `修复` / `重构` / `移除` / `统一` / `补充` / `调整`
- 一个提交可以包含多个相关改动；不要把无关的 feat、refactor、format 混在同一个标题里

### 2.3 推荐与禁止

```text
✅ feat(auth): 实现强制改密与登录安全功能
✅ fix(auth): 刷新 Token 时校验设备记录
✅ refactor(ddd): 引入参数对象规范并修复层间依赖
✅ docs(project): 统一配置命名规范并完善文档导航体系

❌ update
❌ 修改代码
❌ fix bug
❌ feat: 一堆改动
❌ feat(auth): 修改了一些逻辑和样式
```

## 三、type 取值

| type | 用途 | 示例 |
|------|------|------|
| `feat` | 新增业务功能或框架能力 | `feat(threadpool): 新增动态线程池组件` |
| `fix` | 修复 bug、错误行为、安全问题 | `fix(auth): 修复刷新 Token 后在线列表缺失` |
| `refactor` | 不改变外部行为的重构 | `refactor(application): 按职责子包重组应用层` |
| `docs` | 只改文档 | `docs(project): 完善文档导航` |
| `test` | 只增改测试 | `test(message): 补充消息可见性单测` |
| `perf` | 性能优化 | `perf(message): 消息读取改为 SQL 分页` |
| `style` | 纯格式调整，不改变逻辑 | `style(web): 统一 prettier 格式` |
| `build` | 构建脚本、依赖、打包 | `build(maven): 升级 Spring Boot 版本` |
| `ci` | CI/CD 配置 | `ci: 增加前端类型检查` |
| `chore` | 杂项维护，不影响业务代码 | `chore(auth): 清理无用配置` |
| `revert` | 回滚某次提交 | `revert: 回滚 feat(auth) 强制改密` |

判断口径：

- 能改变接口、页面、数据结构、配置行为的，优先 `feat` / `fix`，不要用 `chore` 掩盖
- 只移动包、改类名、抽方法，外部行为不变，用 `refactor`
- 格式化与业务改动通常拆开提交；如果只是少量随行格式，可在 body 说明，不要制造大面积噪声
- 文档和代码一起改时，以主要目的定 type；如果文档是主体，用 `docs`

## 四、scope 取值

scope 表示「主要影响面」，不是文件路径。优先使用以下稳定名称：

| 范围 | scope |
|------|-------|
| 业务服务 | `auth` / `user` / `product` / `order` / `seckill` / `basics` / `gateway` / `ai` |
| 框架与公共 | `framework` / `common` / `starter` |
| 前端 | `admin` / `web` |
| 项目级 | `project` / `docs` / `config` / `security` |
| 具体能力 | `mq-compensation` / `threadpool` / `file` / `export` / `crypto` / `message` |

规则：

- 跨多个服务、但主题是项目级治理的，用 `project`
- 跨多个服务的同一能力改造，用能力名，例如 `mq-compensation`
- 不确定时选**影响最大的那个模块**，不要拼 `auth,user,product`
- scope 不写中文、不写大驼峰、不写文件扩展名

## 五、body 怎么写

简单提交可以只写标题；以下情况必须写 body：

- 修改超过 3 个文件，或跨模块
- 改变接口、表结构、Redis key、MQ topic、配置项
- 修复了一个不容易从标题看出来的 bug
- 有取舍、兼容、回滚风险

body 使用 `-` 列表，一条一个变更点，建议按「改了什么 → 为什么 → 影响」组织：

```text
feat(auth): 实现强制改密与登录安全功能

- 管理员重置密码后强制用户下次登录修改密码
- 记录被替换的旧密码密文到密码历史，复用策略不适用于管理员重置
- 新增修改密码接口，身份从登录态获取而非请求体传入
- 新增登录日志分页查询、在线用户列表及强制踢下线接口
- 设备唯一标识加入终端类型前缀，避免同浏览器多端冲突
```

涉及接口 / 表 / 缓存 / MQ / 配置时，在 body 末尾补一行影响面：

```text
影响面：新增 2 个接口；yy_user_device 无结构变更；无 MQ / 缓存 key 变更
验证：mvn -q -pl youyu-auth/youyu-auth-impl -am test；前端 type-check 通过
```

没有影响面就写「影响面：无」，不要省略到让人猜。

## 六、footer 与破坏性变更

### 6.1 破坏性变更

接口不兼容、表结构不兼容、Redis key 改名、配置项删除、SDK 签名变化，必须在 footer 标注：

```text
BREAKING CHANGE: /api/auth/refresh 不再接受 access token，只接受 refresh token
```

也可以在标题中加 `!`：

```text
feat(auth)!: 刷新接口只接受 refresh token
```

二者选一即可；有 `!` 时 footer 仍建议写清楚迁移方式。

### 6.2 关联事项

仓库没有强制 issue 系统，需要关联时使用：

```text
Refs: #123
Closes: #123
```

不要编造 issue 编号；没有就省略。

## 七、提交粒度与拆分

### 7.1 按可 review / 可回滚拆分，不强制单一意图

一个提交可以包含多个相关改动，例如：

- 同一功能的接口、实现、测试
- 代码 + 对应文档
- 一次修复涉及的多个页面或多个消费方

推荐拆分的信号：

- 改动之间没有业务关联
- 混入大规模格式化、包移动、依赖升级
- 希望其中一部分能独立回滚
- 提交说明已经很难用一句话概括

不要求为了「一个意图」把同一批改动拆成很多小提交；拆得太碎会增加 review 和回溯成本。
关键不是数量，而是**提交内的改动彼此相关、能解释清楚**。

### 7.2 结构性调整通常单独提交

包移动、类重命名、批量格式化、依赖升级，通常与业务改动分开提交。原因：

- review 时能先看结构变更，再看行为变更
- 出问题时可以只回滚业务提交，不把结构调整一起回滚
- `git blame` 不会被大面积移动打断

如果结构性调整与业务改动强绑定、拆开后反而无法编译或无法验证，可以合并提交，
但必须在 body 里写清两部分的范围和验证方式。

### 7.3 不要提交的内容

- `target/`、`dist/`、`node_modules/`、IDE 本地文件
- `.env`、真实密钥、token、证书、数据库导出
- 临时调试日志、`System.out.println`、注释掉的死代码
- 与本次意图无关的格式化改动

## 八、提交前检查

在 `git add` 之前至少确认：

```bash
git status --short          # 只包含本次要提交的文件
git diff --check            # 无空白错误
git diff                    # 自查是否混入无关改动
```

提交前自检：

- [ ] 标题符合 `<type>(<scope>): <subject>`
- [ ] 提交内的改动彼此相关，未混入无关的格式化 / 重构
- [ ] 没有密钥、临时文件、构建产物
- [ ] 受影响模块编译通过
- [ ] 有行为变化时跑了对应测试，或说明为什么没跑
- [ ] 接口 / 表 / 缓存 / MQ / 配置变更已写进 body
- [ ] 破坏性变更已写 `BREAKING CHANGE`

验证命令按改动范围选择，不要求每次全量：

```bash
# 后端受影响模块
mvn -q -pl youyu-auth/youyu-auth-impl -am test

# 前端
npm --prefix youyu-web/youyu-admin run type-check

# 全量编译（发版前 / 跨模块结构变更）
mvn clean install -DskipTests
```

## 九、分支与推送

- 主分支：`main`，保持线性历史，不直接堆临时提交
- 功能分支：`feat/<short-name>`，修复分支：`fix/<short-name>`，重构：`refactor/<short-name>`
- 分支名用小写短横线，例如 `fix/online-device-check`
- 已推送的提交不要 `amend` / 强推 `main`；需要修正时新增提交
- 合并前先 rebase 到最新 `main`，解决冲突后再提交
- 不把多个无关功能塞进一个长期分支；一个分支对应一个可描述的目标

## 十、AI 执行约定

AI 助手在提交相关任务中必须遵守：

1. **不自动提交、不自动推送**，除非用户明确说「提交」「commit」「push」
2. 提交前先看 `git status` / `git diff`，按改动范围分组，不直接 `git add .`
3. 用户只要求改代码时，不擅自把工作区其他修改一起提交
4. 生成提交说明时，标题按本文格式；body 只写实际发生的变更，不编造验证结果
5. 验证命令和结果必须来自实际执行；没跑就写「未执行」，不要写「已通过」
6. 发现工作区有用户未提交的改动时，先说明，不要覆盖、移动或清理
7. 回滚提交用 `revert` 类型，并说明回滚的是哪个提交、为什么

## 十一、示例

### 11.1 新功能

```text
feat(file): 集成 S3 协议对象存储并统一网关路由前缀

- 新增 S3FileStorageGateway，兼容 Cloudflare R2 / MinIO / AWS S3
- 引入 AWS SDK v2 依赖并由根 BOM 管理版本
- 网关路由 /api/v1/** 统一为 /api/basics/**
- 前端 API 路径同步更新

影响面：新增存储实现；网关路由变更；配置新增 S3 段
验证：mvn -q -pl youyu-basics/youyu-basics-impl -am test
```

### 11.2 修 bug

```text
fix(auth): 刷新 Token 时校验设备记录

- refresh 增加 lastVerifiedAt claim，默认每 75 分钟回查一次 yy_user_device
- 设备行不存在或 status=0 时按未登录处理，避免“刷新成功但在线列表没有”
- 旧 Token 没有 claim 时首次刷新立即校验

影响面：无表结构变更；refresh 行为变更；新增配置 auth.device-check.interval-multiplier
验证：mvn -q -pl youyu-auth/youyu-auth-impl -am test
```

### 11.3 重构

```text
refactor(command): 将 Command 类重命名为 Cmd 缩写

- 将 TextGenerateCommand 重命名为 TextGenerateCmd
- 将 TextPolishCommand 重命名为 TextPolishCmd
- 更新所有引用处的 import 和类型使用
- 同步更新构造函数和静态工厂方法的返回类型

影响面：仅类名与引用变化，无接口 / 表 / 配置变更
验证：mvn -q -pl youyu-ai/youyu-ai-impl -am test
```

### 11.4 文档

```text
docs(project): 统一配置命名规范并完善文档导航体系

- nacos-config 下 .yml 统一重命名为 .yaml，与 Data ID 保持一致
- 重写 nacos-config/README.md，补充导入关系与优先级
- docs/README.md 补充 Git 提交规范入口
```

## 十二、自查清单

提交前逐条确认：

- [ ] 标题是 `<type>(<scope>): <subject>`，不是 `update` / `fix bug`
- [ ] type 与改动性质一致，没有用 `chore` 掩盖功能变更
- [ ] scope 是稳定模块名，不是文件路径
- [ ] 提交内的改动能一句话概括；结构变更若与业务混提，body 已说明两部分的边界
- [ ] body 写清了改什么、为什么、影响面
- [ ] 没有提交密钥、临时文件、构建产物、无关格式化
- [ ] 验证命令实际执行过，结果真实
- [ ] 破坏性变更已标注 `BREAKING CHANGE` 或 `!`
- [ ] 没有自动 commit / push（除非用户明确要求）
