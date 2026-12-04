---
name: db-init-check
description: 校验各服务 sql/init-*.sql 的建表规范：yy_ 前缀、主键、COMMENT、InnoDB/utf8mb4、索引命名、逻辑删除字段、禁用 TIMESTAMP 与外键。建表或改表后运行。
---

# db-init-check

改完 `youyu-*/sql/init-*.sql` 后跑一次，把 [数据库设计规范](../../../规范/数据库设计规范.md) 里能从 DDL 静态判断的规则过一遍。

## 何时触发

- 新增 `init-{域}.sql`
- 新增 / 修改 `CREATE TABLE`
- 调整索引、逻辑删除字段

## 怎么跑

```bash
node docs/agents/skills/db-init-check/scripts/check.mjs
```

在仓库根目录执行；也可以 `--root <仓库根>` 指定路径。退出码 `0` 通过，`1` 有问题。

## 检查什么

- 表名 `yy_` 前缀、全小写下划线
- 每张表必须有 `PRIMARY KEY`
- 表必须有 `COMMENT`
- `ENGINE=InnoDB` + `DEFAULT CHARSET=utf8mb4`
- 索引名以 `uk_` / `idx_` 开头
- 存在 `delete_time` 时必须是 `BIGINT NOT NULL DEFAULT 0`
- 禁止 `TIMESTAMP`、`FOREIGN KEY`、`REFERENCES`

## 边界

- 只做文本级静态检查，不连数据库
- 秒杀活动表等「手动管理、不继承基类」的表不受基类字段约束（脚本不检查 create_by/update_by）
- 不检查 COMMENT 是否覆盖每个字段（解析成本高，容易误报）
