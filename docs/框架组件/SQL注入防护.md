# SQL 注入防护（SqlSafeUtils）

> MyBatis-Plus 参数化查询（`#{}`）已挡住绝大部分注入。本工具针对的是
> **无法参数化、必须拼接**的场景：动态排序字段、动态表名/列名、group by 字段等 `${}` 用法。

## 一、什么时候需要

| 场景 | 参数化可用？ | 需要 SqlSafeUtils？ |
|------|------------|-------------------|
| where 条件的值（`where name = #{name}`） | ✅ | ❌ 直接用 `#{}` |
| 动态排序字段（`order by ${field}`） | ❌ 必须拼接 | ✅ 必须 |
| 动态表名 / 列名（动态报表、归档表） | ❌ 必须拼接 | ✅ 必须 |
| 可枚举的动态字段（统计维度等） | 视情况 | ✅ 建议 |

**约定：业务里凡是出现 `${}` 或手拼 SQL 的地方，涉及的字段/表名必须先经本工具校验，
未通过直接抛异常，不允许落到 SQL。** 不要因为"暂时没人传恶意值"就跳过。

## 二、API 用法

### 1. orderBy —— 动态排序字段（最常用）

字段必须在白名单内，方向只能是 ASC/DESC，任一不合法即抛 `ClientFaultException`（HTTP 400）：

```java
// 入参形如 "create_time" / "price desc"，直接校验并返回可拼接片段
String orderBy = SqlSafeUtils.orderBy(
        req.getOrderBy(),
        Set.of("create_time", "price", "sales"),
        "create_time");          // 缺省时默认字段（传 null 表示不允许为空）
// → "create_time desc"（方向小写规范化）

// MyBatis XML / @Select 中拼接：
// ORDER BY ${orderBy}
```

防的攻击：`?orderBy=(case when ... then ... end)`、`?orderBy=1; drop table ...` 等注入
（order by 无法参数化，是注入重灾区）。

### 2. identifier —— 动态表名/列名合法性校验

只允许字母、数字、下划线，返回去除空白后的原值便于直接拼接：

```java
String table = SqlSafeUtils.identifier(req.getTableName());  // 非法直接抛异常
// SQL 中: SELECT * FROM ${table}
```

### 3. whitelist —— 可枚举动态字段严格白名单

比 `identifier` 更严格：必须命中白名单，适用于取值空间有限、可枚举的字段：

```java
String dim = SqlSafeUtils.whitelist(req.getDimension(), Set.of("day", "week", "month"));
```

## 三、边界说明

- 工具只做**标识符**校验，业务字段的**值**（用户名、金额等）永远走 `#{}` 参数化，不需要本工具
- 抛出的是 `ClientFaultException`（`AssertParam` 同款），全局处理器统一转成 **HTTP 400**；参数来自前端，
  归「调用方违约」而不是服务端故障，不要包 try-catch 吞掉或改判 200
- 白名单应定义为服务端常量（如 Mapper/Service 中的 `Set.of(...)`），不要从前端接口下发
