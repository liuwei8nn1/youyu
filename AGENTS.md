# YouYu - Agent 指南

> 本文件是 AI 助手的入口路由器。根据你要做的事情，按需跳转到对应文档，无需一次性读完所有细节。

## 项目身份

基于 Spring Boot 4 + Spring Cloud 2025 + Java 25 的微服务电商项目。

| 属性 | 值 |
|------|-----|
| 语言 / 框架 | Java 25 + Spring Boot 4 + Spring Cloud 2025 |
| 注册 & 配置 | Nacos |
| 缓存 | Redis（Redisson） |
| 消息队列 | RocketMQ |
| 数据库 | MySQL + MyBatis-Plus |
| 构建工具 | Maven |

## 全局约束（始终加载）

- **Java 25**：低版本无法编译
- **全量编译**：必须从根目录执行 `mvn clean install -DskipTests`
- **服务间调用**：通过 Feign + SDK，禁止直接依赖其他服务的 impl 模块
- **API 模块纯净**：`*-api` 只能依赖 youyu-common
- **循环依赖**：严禁模块间循环依赖
- **Lombok + MapStruct**：不要手动修改 annotationProcessorPaths 顺序
- **无历史包袱**：个人项目、尚未上线。不需要考虑存量数据/存量环境兼容/历史数据表的修改ddl。不写兼容性分支、不写“旧版本曾经…”式叙述、不在 SQL 里附存量升级脚本；发现问题直接改到当前最优形态，文档只描述现状

## 模块架构速览

```
基础设施: youyu-common → youyu-framework → youyu-starter
公共服务: youyu-basics（file + notification）
网关:     youyu-gateway
业务服务: youyu-auth / youyu-user / youyu-product / youyu-order / youyu-seckill / youyu-ai
```

每个业务服务：`*-api` → `*-impl` → `*-bootstrap` → `*-sdk`

## 按任务导航

| 你要做什么 | 读什么 |
|------------|--------|
| 🧠 **了解项目全貌** | `docs/架构/项目知识库总览.md` |
| 🏗️ **启动 / 运行项目** | `docs/agents/AGENTS-启动运维.md` |
| ✍️ **编写 / 修改代码** | `docs/agents/AGENTS-编码速查.md` + `docs/规范/开发规范.md` |
| 🏛️ **理解 DDD 分层** | `docs/架构/DDD分层.md` |
| 📦 **使用框架组件** | `docs/框架组件/` 对应文档（MQ / 缓存 / 限流 / 导出等） |
| 🧱 **理解模块职责** | `docs/架构/模块职责划分.md` |
| 🔒 **安全相关规范** | `docs/规范/安全规范.md` |
| 🔍 **Code Review** | `docs/规范/开发规范.md` 检查清单 |
| 🐛 **排查问题** | `docs/最佳实践/最佳实践与常见问题.md` |
| ⚡ **快速查代码片段** | `docs/速查/快速参考手册.md` |
| 📋 **查看待办** | `docs/待办清单.md` |