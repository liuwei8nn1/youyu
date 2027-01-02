# Java 导包规范参考

> 本文件记录 `optimize-imports` 技能的判定/排序规则，以及本项目（youyu）与导包相关的现行约定。
> 项目通用编码约束见 [AGENTS-编码速查.md](../../../AGENTS-编码速查.md)，分层与模块边界见 [DDD分层](../../../../架构/DDD分层.md) 与 [模块职责划分](../../../../架构/模块职责划分.md)。

## 1. 项目包名结构

`com.youyu.<服务>.<层>`，各业务服务（`auth` / `user` / `product` / `order` / `seckill` / `ai` / `basics`）结构一致：

- `com.youyu.<svc>.api`：跨服务契约（DTO / Feign 接口 / 常量），只能依赖 `youyu-common`
- `com.youyu.<svc>.application`：应用服务编排
- `com.youyu.<svc>.domain`：领域模型、仓储接口、领域服务
- `com.youyu.<svc>.infrastructure`：持久化、外部适配器
- `com.youyu.<svc>.interfaces`：Controller、VO、Converter
- 基础设施与框架：`com.youyu.common`、`com.youyu.framework`、`com.youyu.starter`

## 2. 项目现行 import 约定（摘自 `docs/agents/AGENTS-编码速查.md`）

- §7：**同包多类用通配符**，如 `import com.youyu.basics.api.file.dto.*;`
- 仅按需导入，不保留未使用 import；静态导入只用于常量类、工具类静态方法、枚举值

## 3. 导包分组排序规则（由 `.editorconfig` 驱动，与 OpenIDEA 内置 LSP 一致）

根目录 `.editorconfig` 的 `[*.java]` 段：

```ini
ij_java_imports_layout = *,|,javax.**,java.**,|,$*
ij_java_class_count_to_use_import_on_demand = 5
ij_java_names_count_to_use_static_import_on_demand = 5
```

实际布局：

```
组 1: 除 java.* / javax.* 以外的全部普通导入（com / jakarta / lombok / org 等，按完整路径码点序）
<空行>
组 2: javax.*（按完整路径码点序）
      java.*（按完整路径码点序；与 javax.* 之间不空行）
<空行>
组 3: import static（单独分组，最后，按完整路径码点序）
```

- 组 1 与组 2、组 2 与组 3 之间各保留**一个空行**。
- 组内按完整导入路径码点序（不使用 locale 排序，保证跨机器结果一致）。
- `javax.*` 排在 `java.*` 之前，不是纯字典序。OpenIDEA 内置的 java-analyzer 在没有 `.editorconfig` 时默认布局是 `*,|,$*`（普通导入全部按字典序排一起），因此必须保留这份 `.editorconfig`，否则编辑器快捷键整理的排序会与项目约定、脚本不一致。

## 4. 未使用与冗余导入

- **未使用**：import 的最后一段（类名 / 静态成员名）在 import 块以外的全文（含注释、Javadoc）里没有作为独立标识符出现过 → 一定未使用，直接删除。
  - 标识符按独立单词匹配（`Foo` 不匹配 `FooBar`）；Java 标识符允许 `$`、`_`、Unicode 字母。
  - 出现过的（哪怕只在注释/字符串里）按「用到」保留。
  - 通配符 `pkg.*` 不判断未使用、不删除。
- **重复**：完全相同的 import 行只保留一行。
- **同包**：普通导入的包与当前文件 `package` 相同 → 删除。
- **java.lang**：`import java.lang.String`、`import java.lang.*` → 删除；嵌套类 `java.lang.Thread.State` 保留。
- **通配符冲突**：已有 `pkg.*` 时，同一包的 `pkg.Class` 通常视为冗余删除（按最后一级判断，去掉最后一段后包路径相同才归为一组；`pkg.*` 不覆盖子包，`pkg.sub.Class` 保留）。
  静态导入同理：已有 `import static pkg.Class.*` 时，`import static pkg.Class.MEMBER` 删除。
  **例外**：同组存在其他包的通配符时，简单类名可能冲突，保留显式导入用于消歧义，不做删除。

## 5. 通配符合并规则

- **阈值**：同一包的具体导入数量**达到**阈值即合并为 `pkg.*`（与 OpenIDEA java-analyzer 的 `>=` 语义一致）。
  默认阈值 5（即 5 个及以上合并），定义在脚本顶部 `IMPORT_CONFIG.wildcardThreshold`，并与 `.editorconfig` 的 `ij_java_class_count_to_use_import_on_demand` 保持相等。
- 静态导入：同一个类的静态成员数量**达到**阈值即合并为 `import static pkg.Class.*`，
  默认阈值 5，定义在 `IMPORT_CONFIG.staticWildcardThreshold`，并与 `ij_java_names_count_to_use_static_import_on_demand` 保持相等。
- **所有包统一规则**：没有白名单，不单独区分项目内部包。
- **计数只算清理后保留的具体导入**（未使用的先删，不参与计数）。
- **不展开**已有 `pkg.*`：脚本识别不出 `.*` 后面实际用到几个类，保持原样；`--check` 也不把多余的 `pkg.*` 当问题。
- **只在无通配符时合并**：组内已有任何通配符，或本轮有多个包同时达到阈值（会生成多个通配符）时，不再合并具体导入，避免多个通配符并存导致简单类名歧义；同包已有 `pkg.*` 时只处理冗余删除/歧义保护。

> 已知差异：配置阈值后 OpenIDEA 整理 import 时还会把「用到不足阈值个名字」的已有 `pkg.*` 展开成具体导入（依赖其类型解析）；脚本只合并不展开，两边不会无限来回翻转，但脚本 `--check` 不把多余通配符视为问题。
> 调整阈值时同步修改脚本 `IMPORT_CONFIG` 与根 `.editorconfig` 的两个键，并接受存量文件以新阈值为准的事实。

## 6. 静态导入规范

- 仅用于：常量类（`CacheConstants.*`）、工具类静态方法（`Collections.emptyList`）、测试断言（`Assertions.*` / `Mockito.*`）
- 单独分组在最后，不与普通导入混排
- 同一个类的静态成员达到阈值（默认 5）即合并为 `import static pkg.Class.*`；
  已有 `import static pkg.Class.*` 时，删掉 `import static pkg.Class.MEMBER`（脚本口径；OpenIDEA 会按实际用到数量决定保留或展开）

## 7. 代码生成 / Review 检查清单

- [ ] 无未使用的具体 import（判断依据：最后一段在 import 块以外全文未作为独立标识符出现）
- [ ] 无完全重复的 import 行
- [ ] 无同包 import、无 `java.lang` 直接类 / `java.lang.*` import
- [ ] 无 `import pkg.*` 与同包 `import pkg.Class` 共存（子包 `pkg.sub.Class` 不算）
- [ ] 同包具体导入达到阈值（默认 5，即 5 个及以上）应合并为 `.*`
- [ ] 分组顺序正确：其他导入 → `javax.*` / `java.*` → static
- [ ] 组间单空行，组内按完整路径码点序
- [ ] 已有 `pkg.*` 不展开、不报错

## 8. 相关文档

- [AGENTS-编码速查.md](../../../AGENTS-编码速查.md) — §7 import：同包多类用通配符
- [DDD分层](../../../../架构/DDD分层.md) — 各层职责与依赖方向
- [模块职责划分](../../../../架构/模块职责划分.md) — 服务模块边界
- [AI开发规范](../../../../规范/AI开发规范.md) — 复用优先、只改需求涉及的行

## 9. CI 门禁建议

```powershell
# 只检查本次改动/新增的 Java 文件
git diff --name-only --diff-filter=ACM -- '*.java' | ForEach-Object {
  node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --check $_
}
```

失败时退出码 1，stderr 列出有问题的文件及变化类型（removed / merged -> * / reordered）。