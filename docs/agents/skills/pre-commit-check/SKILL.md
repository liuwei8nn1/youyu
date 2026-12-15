---
name: pre-commit-check
description: 提交前统一检查：并行跑表单注解 / i18n / 建表三个静态校验，再并行编译后端和前端 type-check。改完代码准备提交时运行。
---

# pre-commit-check

把「提交前该跑的命令」串成一条，避免漏跑或只跑一半。

## 何时触发

- 准备提交代码前
- 改完后端模块 / 前端页面 / SQL / 国际化资源后

## 怎么跑

```bash
# 完整检查
node docs/agents/skills/pre-commit-check/scripts/check.mjs

# 只跑静态校验，跳过编译与前端（快速自检）
node docs/agents/skills/pre-commit-check/scripts/check.mjs --skip-build --skip-frontend

# 增量编译（只改了小几个类时最快；怀疑产物陈旧时别用）
node docs/agents/skills/pre-commit-check/scripts/check.mjs --incremental

# 调并行线程数（默认 min(4, CPU/2)）
node docs/agents/skills/pre-commit-check/scripts/check.mjs -j 6
```

在仓库根目录执行。退出码 `0` 全部通过，`1` 有步骤失败。

## 执行顺序

1. 并行跑三个静态校验（互不依赖，输出等全部结束按固定顺序打印）：
   `form-annotation-check` → `i18n-check`（资源 key 对称性、常量引用）→ `db-init-check`（建表 DDL 规范）
2. `mvn -T <jobs> clean install -DskipTests`（除非 `--skip-build`；`--incremental` 时去掉 `clean`）
3. 前端 `npm run type-check`（除非 `--skip-frontend`）

先跑快校验，失败就不浪费时间编译。静态校验只读源码，并行不会互相干扰；
编译仍是单进程 reactor 并行（`-T`），不加 `--incremental` 时保持 `clean` 语义不变。

## 耗时参考（16 逻辑核，44 个模块，离线）

| 命令 | 耗时 |
|------|------|
| `mvn install -DskipTests`（串行，增量） | 72.6s |
| `mvn -T 4 install -DskipTests`（增量） | 49.9s |
| `mvn clean install -DskipTests`（串行） | 561.1s |
| `mvn -T 4 clean install -DskipTests`（本脚本默认） | 364.1s |
| `-T 8 clean install` | 406.1s（比 `-T 4` 更慢，别开更高） |

**`clean` 才是大头**：干净构建 561s，增量只要 72.6s。日常改少量类用 `--incremental`，
合并前或怀疑产物陈旧时再跑一次默认的 `clean`。并行在 clean 全量上只有 1.5 倍左右 ——
44 个模块是 api → impl → sdk → bootstrap 的依赖链，宽度不够，线程给多了反而互抢 IO。

## 增量编译什么时候不能用

Maven 的增量粒度是**模块**：改了 `youyu-order-impl` 的任意一个文件，它会把该模块 39 个源文件整个重编
（日志 `Compiling 39 source files`），其余 43 个模块打印 `Nothing to compile`。所以「我改的代码会不会没被编进去」
不用担心，它不会只编一半。

真正的风险是 **target 里残留了源码已经不存在的东西**，遇到下面几种情况必须 `clean`：

- 删类、改类名、改包名 → `target/classes` 里旧 `.class` 不会被删
- 删资源文件（`messages*.properties`、mapper xml、`sql/`）→ 旧文件还在 `target/classes`，运行时照样读得到
- 改 MapStruct 映射接口 / Lombok 注解 → `target/generated-sources` 里旧实现可能残留
- 改父 pom、依赖版本、编译器插件配置

口诀：**改方法体、加类、改常量、改注解 → 增量安全；删 / 改名 / 改包 → 先 clean**。

## 边界

- 不做 git 操作（不自动 add / commit / 检查暂存区）
- 不做代码格式检查（项目未引入 formatter）
- 编译产物与日志不落仓库；`logs/`、`target/` 已在 `.gitignore`
