---
name: test-runner
description: 并行跑 Maven 测试：模块级并行 + 默认离线 + 只跑改动模块，跑完汇总 surefire 报告。要跑单测/回归、或嫌 mvn test 太慢时用。
---

# test-runner

`mvn test` 慢的两个原因：**44 个 reactor 模块串行构建**、每次都要回远端查 SNAPSHOT 元数据。
这个脚本把模块并行、离线优先、按改动筛选三件事包好，并在结束时给一份 surefire 汇总。

## 何时触发

- 改完代码要跑单测 / 回归
- 只想跑改动的模块（`--changed`）
- `mvn test` 跑完只有一屏刷过去，想知道哪个类最慢、失败在哪

## 怎么跑

```bash
# 全量并行（默认 min(4, CPU/2) 个模块并行、离线）
node docs/agents/skills/test-runner/scripts/test.mjs

# 只跑改动命中的模块
node docs/agents/skills/test-runner/scripts/test.mjs --changed

# 指定模块、加大并行度
node docs/agents/skills/test-runner/scripts/test.mjs -m youyu-auth,youyu-framework -j 6

# 依赖没在本地仓库、离线解析失败时
node docs/agents/skills/test-runner/scripts/test.mjs --online
```

退出码 `0` 全过，`1` 有测试失败，`2` 用法错误。

## 内部做了什么

1. 从根 `pom.xml` 的 `<module>` 读顶层模块，只保留真正有 `src/test/java` 的
2. `--changed` 用 `git status --porcelain` + `git diff --name-only HEAD` 取改动路径首段
3. 一条 `mvn -B -T <jobs> -o -fae test`（指定模块时加 `-pl`）
   —— 单进程 reactor 保证依赖顺序，不用自己拼并发
4. 结束后只读本次运行写出的 `target/surefire-reports/TEST-*.xml`，汇总用例数 / 失败 / 最慢的类

## 边界与风险

- **只 test 不 install**：下游模块用的是本地仓库里的上游 SNAPSHOT。改了 `youyu-common` / `youyu-framework`
  的签名，先 `mvn -pl youyu-common install -DskipTests` 再跑测试，否则测的是旧 jar
- `--junit-parallel` 是**用例级**并行，项目里有测试改 `System.setProperty`、共享静态缓存，
  并发执行会互相污染；只有确认目标模块无共享状态时再开
- 并行度别超过物理核数的 1.5 倍：surefire 每个模块都会 fork 一个 JVM，内存吃得比 CPU 更狠
- 不做覆盖率统计（项目未接 jacoco）