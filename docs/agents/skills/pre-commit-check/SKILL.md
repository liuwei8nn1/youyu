---
name: pre-commit-check
description: 提交前统一检查：先跑 i18n 与建表静态校验，再跑后端全量编译和前端 type-check。改完代码准备提交时运行。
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

# 只跑静态校验，跳过编译（快速自检）
node docs/agents/skills/pre-commit-check/scripts/check.mjs --skip-build --skip-frontend
```

在仓库根目录执行。退出码 `0` 全部通过，`1` 有步骤失败。

## 执行顺序

1. `i18n-check`（资源 key 对称性、常量引用）
2. `db-init-check`（建表 DDL 规范）
3. `mvn clean install -DskipTests`（除非 `--skip-build`）
4. 前端 `npm run type-check`（除非 `--skip-frontend`）

先跑快校验，失败就不浪费时间编译。

## 边界

- 不做 git 操作（不自动 add / commit / 检查暂存区）
- 不做代码格式检查（项目未引入 formatter）
- 编译产物与日志不落仓库；`logs/`、`target/` 已在 `.gitignore`
