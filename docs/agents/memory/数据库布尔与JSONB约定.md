# 数据库布尔与 JSONB 约定

> 权威文档：[`docs/规范/数据库设计规范.md`](../../规范/数据库设计规范.md)（类型选型与 checklist 在那边，这里只记改造后的现状与排查要点）

## 布尔列

- PostgreSQL 有原生 `BOOLEAN`：Java 侧是 `Boolean` 的列一律用 `BOOLEAN`（驱动原生映射），**不再**用 `SMALLINT 0/1` + 全局 `BooleanSmallintTypeHandler`（该 handler 与 `DataAutoConfiguration` 里的全局注册已删除）。
- 当前已改为 `BOOLEAN` 的 5 列（排查存量数据时对照）：
  - `yy_employee.owner`
  - `yy_product.seckill`
  - `yy_user_identity.enabled`
  - `yy_user_identity.must_change_password`
  - `yy_login_log.success`
- 存量例外：其它「布尔语义但 Java 侧是 `Integer`」的状态/标记列（`enabled` / `is_default` / `pinned` / `visible` / `builtin` 等）目前仍是 `SMALLINT 0/1`，暂不随本轮改造；**新增布尔语义列优先 `BOOLEAN` + Java `Boolean`**，不要继续新增 `SMALLINT` 布尔列；多态枚举才用 `SMALLINT`。这三类不要混为一谈。
- MySQL 的 `BOOLEAN` / `BOOL` 只是 `TINYINT(1)` 的别名，没有独立布尔存储类型；本项目数据源是 PostgreSQL，直接用原生 `BOOLEAN`。

## JSONB 与 `stringtype=unspecified`

- 已全仓移除 JDBC 参数 `stringtype=unspecified`（9 处数据源/部署配置 + 3 处文档示例 + 脚手架模板）。原因：这个开关是全局的，会掩盖所有 string 写入的隐式类型推断，属于「用环境兜代码」。
- 去掉它之后，JSONB 写入必须带类型，靠字段级 [`JsonbStringTypeHandler`](../../../youyu-framework/src/main/java/com/youyu/framework/datasource/mybatis/JsonbStringTypeHandler.java)（`setObject(..., Types.OTHER)`，读走 `getString`；**只挂字段，不全局注册**）。
- 当前挂 handler 的 9 个 JSONB 字段（DO 均带 `@TableName(autoResultMap = true)`）：
  - `AiTurnDO`：`keywords` / `queryTokens` / `selectedChunks` / `candidateChunks`
  - `AiToolCallDO`：`arguments` / `result`
  - `MessageDO.audienceValue`
  - `OrderDO.receiverInfo`
  - `DeadLetterDO.headersJson`
- **坑**：MyBatis-Plus 的 `UpdateWrapper.set(...)` 不吃字段注解，Wrapper 直写时必须显式传第三参数 `typeHandler=`（`AiTurnRepositoryImpl.updateResult` 已补）。
- 为什么去掉全局开关是安全的：SAA `PostgresSaver` 写检查点用 `?::jsonb`、`yy_message` 受众查询用 `@> jsonb_build_array(CAST(? AS TEXT))`、`embedding` 列用 `CAST(? AS vector)`，都自带显式类型，不依赖 unknown 推断。
- 以后新增 JSONB 列：DDL 用 `JSONB`，DO 字段挂 `JsonbStringTypeHandler` + `autoResultMap = true`，否则写入报 `column "xxx" is of type jsonb but expression is of type character varying`。
