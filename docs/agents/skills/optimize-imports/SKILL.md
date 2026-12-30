---
name: optimize-imports
description: Java 导包优化与清理。对齐 OpenIDEA 内置 java-analyzer LSP 的 Organize Imports 规则（由根目录 `.editorconfig` 驱动）的 CLI 版：删除未使用/重复/同包/java.lang 的 import，同一包具体导入「达到」阈值（默认 5）合并为 `.*`（静态导入同一类「达到」阈值默认 5 合并为 `import static X.*`），按布局（其他导入 → 空行 → javax/java，javax 在前 → 空行 → static）分组排序；不展开已有 `.*`。用于 AI 改完 Java 代码后的自动清理、代码 Review、CI 检查；支持单文件 / 小目录 / 小模块。
---

# Java 导包优化技能

给一个 Java 文件或目录（**建议小范围**：单文件 / 某个包目录 / 小模块），检测并修复：

1. **未使用 import 直接删除**：import 的最后一段（类名 / 静态成员名）在 import 块以外的全文（含注释、Javadoc）里没有作为独立标识符出现过 → 判定未使用，直接删。
   - 找不到 ⇒ 一定没用到；找得到 ⇒ 当成用到（注释、字符串、同名类里的提及也算，不区分注释引用还是真实引用）。
   - **通配符 `pkg.*` 不参与判断、不删除**（不知道包里有哪些类，保持原样）。
2. **冗余 import 删除**：
   - 完全重复的 import 行只留一行；
   - 普通导入与当前文件**同包**（`import 当前包.类`）→ 删；
   - `java.lang` 下的直接类（如 `import java.lang.String`、`import java.lang.*`）→ 删（`java.lang.Thread.State` 这类嵌套类保留）；
   - 已有 `pkg.*` 时，同一包的具体导入 `pkg.Class` 通常冗余 → 删（`pkg.*` 不覆盖子包，`pkg.sub.Class` 保留）；`import static pkg.Class.*` 与 `import static pkg.Class.MEMBER` 同理。**例外**：同组存在其他包的通配符时（多个通配符并存，简单类名可能冲突），保留显式导入用于消歧义。
3. **达到阈值合并为通配符**：同一包下的具体导入**达到**阈值（默认 5，即 5 个及以上）→ 合并为 `pkg.*`；同一个类的静态导入**达到**阈值（默认 5）→ 合并为 `import static pkg.Class.*`。
   - 所有包统一规则，**没有白名单**，也不单独区分项目内部包；
   - 语义是 `count >= 阈值`（与 OpenIDEA 内置 java-analyzer 的 `>=` 语义一致）；计数只算经过上面清理后仍保留（判定为用到）的具体导入。
   - **存在通配符时跳过合并**：组内已有任何通配符（`pkg.*` 或静态 `pkg.Class.*`），或本轮有多个包同时达到阈值（会生成多个通配符）时，不再把具体导入合并为通配符，避免引入跨包同名类歧义。
   - 注意：配置了阈值的 OpenIDEA 在整理时还会把「用到不足阈值个名字」的已有 `pkg.*` **展开**成具体导入（需要类型解析判断用到了哪些类）；本脚本不做展开，只合并，两边对已有通配符的处理存在这一已知差异。
4. **不展开已有的 `pkg.*`**：脚本识别不出 `.*` 后面实际用到几个类，因此已有通配符保持原样；`--check` 也不会把多余的 `pkg.*` 当问题。
5. **分组排序**（由根目录 `.editorconfig` 的 `ij_java_imports_layout` 驱动，OpenIDEA 与脚本共用这一份配置）：
   ```
   import all other imports（第三方 + 项目内部，按完整路径码点序）
   <空行>
   import javax.*（按完整路径码点序）
   import java.*（按完整路径码点序）
   <空行>
   import static all other imports（按完整路径码点序）
   ```
   - 组 1：除 `java.*` / `javax.*` 以外的全部普通导入（`com.*`、`jakarta.*`、`lombok.*`、`org.*` 等统一按完整路径码点序）
   - 组 2：`javax.*` 在前、`java.*` 在后，两组之间**不空行**，组内按完整路径码点序
   - 组 3：所有静态导入，单独一组放最后，按完整路径码点序
   - 不同大组之间保留**一个空行**
   - 说明：OpenIDEA 内置 Java LSP（java-analyzer）的 Organize Imports 实现（不是 IDE 编辑器通病，也不是 LSP 协议标准）在**没有 `.editorconfig` 时默认布局是 `*,|,$*`**，也就是所有普通导入按字典序排一起；项目根 `.editorconfig` 已写明 `ij_java_imports_layout = *,|,javax.**,java.**,|,$*` 和两个阈值键，按快捷键整理即与脚本输出一致。不要删掉这些键。
6. **只改 import 块**：包声明、类体、缩进、CRLF/LF 行尾不变。import 块内夹了注释时跳过该文件并打 `[skip]`。

## 配置（唯一调整入口）

阈值集中在脚本顶部的 `IMPORT_CONFIG`，并与根目录 `.editorconfig` 的 `[*.java]` 保持相等：

```js
export const IMPORT_CONFIG = {
	wildcardThreshold: 5,         // 对应 .editorconfig: ij_java_class_count_to_use_import_on_demand
	staticWildcardThreshold: 5    // 对应 .editorconfig: ij_java_names_count_to_use_static_import_on_demand
};
```

当前约定为 5（达到 5 个即合并）；改阈值时两处一起改。

## 推荐用法（先小范围）

脚本路径：`docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs`

```powershell
# 干跑单文件：只打印 diff，不改文件（默认就是 dry-run）
node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs youyu-ai/youyu-ai-impl/src/main/java/com/youyu/ai/application/service/AiChatApplicationService.java

# 干跑小模块 / 小目录
node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --dry-run youyu-ai/youyu-ai-impl/src/main/java

# 确认 diff 后原地优化（删未使用/冗余、按阈值合并、重排）
node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --write youyu-ai/youyu-ai-impl/src/main/java/com/youyu/ai/application/service

# CI / 门禁检查：整理后无变化才通过；exit 0=干净，1=有问题
node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --check youyu-ai/youyu-ai-impl/src/main/java

# 管道模式：stdin 读源码，stdout 出结果
Get-Content -Raw Foo.java | node docs/agents/skills/optimize-imports/scripts/optimize-imports.mjs --stdin --stdout
```

> 目录会递归扫描 `.java`（跳过 `.git` 等隐藏目录、`target`、`build`、`node_modules`）。
> AI 写代码后只对**本次改动/新增的文件**跑 `--write`，不要全仓或整个模块 `--write`（避免重写别人没改过的文件、制造冲突）。
> 仓库存量文件未必全部符合当前规则，全仓 `--check` 会报出一批历史文件，属正常现象，门禁时只检查本次改动范围。

## 参数

| 参数 | 说明 |
|---|---|
| `<path>` | 文件或目录（必填，`--stdin` 时可省略） |
| `--dry-run` | 只输出 diff，不写文件（默认） |
| `--write` | 原地修改文件（任何 import 块变化都会写回） |
| `--check` | 检查文件整理后是否还有变化（未使用/冗余/待合并/待排序），exit 0=干净，1=有问题（CI 用）；已有 `pkg.*` 不算问题 |
| `--wildcard-threshold N` | 普通导入：同一包具体导入**达到** N 个即合并为 `*`，默认 5，`0`=不合并（支持 `--wildcard-threshold=N`） |
| `--static-wildcard-threshold N` | 静态导入：同一个类静态成员**达到** N 个即合并为 `*`，默认 5，`0`=不合并（支持 `--static-wildcard-threshold=N`） |
| `--keep-explicit` | 不合并为通配符（仍会删未使用/冗余、去重、排序） |
| `--stdin` | 从 stdin 读取 Java 源码 |
| `--stdout` | 结果写 stdout（配合 `--stdin` 管道用） |
| `--encoding` | 文件编码，默认 `utf8` |

## 处理规则（硬约定）

### 1. 未使用直接删除

```java
// 优化前
import com.youyu.user.domain.model.User;      // 类体里出现过 User -> 保留
import com.youyu.user.domain.model.UserCoin;  // 全文未出现 UserCoin -> 删除
```

判定用的标识符匹配是**独立单词**：只导入了 `Foo`、代码里只有 `FooBar`，不算出现 `Foo`；Java 标识符允许 `$`、`_`、Unicode 字母，边界按这些判断。注释和字符串里提到类名算「找到」（保留），宁可多留不误删。

### 2. 冗余删除

```java
package com.youyu.user.domain.model;

import com.youyu.user.domain.model.User;   // 同包 -> 删
import java.lang.String;                  // java.lang 直接类 -> 删
import java.lang.*;                       // java.lang.* -> 删
import java.lang.Thread.State;            // 嵌套类 -> 保留
import java.util.List;
import java.util.List;                    // 重复 -> 删
```

```java
// 通配符冲突：pkg.* 已存在，同包具体导入删掉
import com.youyu.user.domain.model.*;
import com.youyu.user.domain.model.User;        // 删
// pkg.* 不覆盖子包，pkg.sub.Class 保留
import com.youyu.user.domain.*;
import com.youyu.user.domain.model.User;        // 保留
```

静态导入同理：

```java
import static com.youyu.common.constant.CacheConstants.*;
import static com.youyu.common.constant.CacheConstants.USER_CACHE_KEY; // 删
```

### 3. 达到阈值合并（`>= N`，默认 N=5）

```java
// 优化前：java.util 下 5 个具体导入（且都被引用） -> 5 >= 5，合并
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
// 优化后
import java.util.*;
```

```java
// 只有 4 个（4 >= 5 不成立）-> 保持显式
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
```

- 所有包（`java.*`、`javax.*`、Spring、项目内部包等）统一规则，没有白名单；
- 计数只算清理后保留的具体导入（未使用的已经先删掉，不参与计数）；
- 已有 `pkg.*` 时不展开，也不会再合并。

### 4. 分组与排序

```java
import com.youyu.common.util.StringUtil;
import com.youyu.user.domain.model.User;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;

import javax.crypto.SecretKey;
import java.util.List;
import java.util.Map;

import static com.youyu.common.constant.CacheConstants.USER_CACHE_KEY;
import static java.util.Collections.emptyList;
```

- 组 1：其他全部普通导入（`com.*`、`jakarta.*`、`lombok.*`、`org.*` 等，按完整路径码点序）
- 组 2：`javax.*` 在前、`java.*` 在后，组内按完整路径码点序，**两组之间不空行**
- 组 3：所有静态导入（单独一组放最后，按完整路径码点序）
- 组 1 与组 2、组 2 与组 3 之间各保留**一个空行**

## 输出格式

### `--dry-run` / 默认

```
=== AiChatApplicationService.java ===
--- diff ---
 import com.youyu.ai.api.constant.AiI18nKey;
 ...
-import com.youyu.common.model.Currency;
 ...
-import static com.youyu.ai.api.constant.AiI18nKey.FOO;
 ...
Summary: 17 removed, 0 added
```

多文件时末尾给汇总：

```
=== Summary ===
Files scanned: 24
Files changed: 1
Imports removed: 17
Imports added: 0
Merged to wildcard: 0
```

### `--check`

- 整理后无变化：exit 0，无输出
- 有问题：exit 1，stderr：

```
[check] 1 file(s) with import issues:
  youyu-ai\youyu-ai-impl\src\main\java\com\youyu\ai\application\service\AiChatApplicationService.java: 17 removed, 1 merged -> *, reordered
```

### `--write`

```
[write] youyu-ai\youyu-ai-impl\src\main\java\com\youyu\ai\application\service\AiChatApplicationService.java
```

## 适用范围 / 限制

- 适用于 Java 源码中标准的单行 `import` / `import static` 语句；多行 import（很少见）请先用格式化工具单行化。
- import 块内夹有注释的文件会被跳过（打印 `[skip]`），避免重排时丢注释。
- 未使用判断是**保守的文本标识符扫描**，不做类型解析：注释/字符串里提到类名会算作「用到」（多留）；找不到才删（一定未使用）。
- 通配符 `pkg.*` 不判断未使用、不展开、不删除。
- 白名单不存在：所有包统一按 `>= 阈值` 合并。
- 文件编码默认 UTF-8，可传 `--encoding`。

## 代码生成 / Review 建议

1. AI 生成完 Java 代码后，对**本次改动/新增的文件**跑 `--write`，别全仓直接 `--write`。
2. 提交前对改动范围跑 `--check`：`git diff --name-only --diff-filter=ACM -- '*.java'` 逐个检查，无输出即通过。
3. 参考规范：`docs/agents/AGENTS-编码速查.md` §7（同包多类用通配符）；详细规则见 `references/java-import-rules.md`。

## 依赖

- Node.js 18+（仅用内置模块 `fs`、`path`、`url`，零外部依赖）