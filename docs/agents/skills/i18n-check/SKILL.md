---
name: i18n-check
description: 校验国际化资源一致性：中英文 key 是否对称、文件内是否有重复 key、I18nKey 常量引用的 key 是否都存在。新增或修改用户文案后运行。
---

# i18n-check

改完 `messages*.properties` 或 `*I18nKey.java` 后跑一次，防止只加中文漏英文、或常量引用了不存在的 key。

## 何时触发

- 新增 / 修改面向用户的异常文案、校验提示
- 新增 `XxxI18nKey` 常量
- 调整 `messages.properties` / `messages_zh_CN.properties`

## 怎么跑

```bash
node docs/agents/skills/i18n-check/scripts/check.mjs

# 打印并发度与耗时
node docs/agents/skills/i18n-check/scripts/check.mjs --timing
```

在仓库根目录执行；也可以 `--root <仓库根>` 指定路径。退出码 `0` 通过，`1` 有问题。

目录遍历和文件读取是有界并发（默认 `min(32, CPU×4)`），解析在内存里同步做，
问题按文件路径排序输出 —— 并发度改了也不会让输出顺序抖动。

## 检查什么

1. 同一目录下 `<base>.properties`（英文默认）与 `<base>_zh_CN.properties` 的 key 集合必须一致
2. 单个资源文件内不允许重复 key（后面的会静默覆盖前面的）
3. `*I18nKey.java` 里的字符串常量必须能在资源文件中找到

## 边界

- 只做确定性校验，不扫描 Java 里的硬编码中文（误报率高，需要时再单独加）
- `_en.properties` 可缺省，默认文件即英文；存在时同样参与对称校验
- 资源 key 在、但代码没引用，不算问题（可能被字符串直接引用）
