# YouYu 微服务脚手架

基于 **Java 25 + Spring Boot 4.0.5 + Spring Cloud 2025.1.0 + Spring Cloud Alibaba 2025.1.0.0** 的微服务脚手架（内置秒杀场景演示），采用 DDD（领域驱动设计）架构。

## 模块架构

```
基础设施层: youyu-common → youyu-framework → youyu-starter
公共服务层: youyu-basics（file + notification）
网关服务:   youyu-gateway
业务服务层: youyu-auth, youyu-user, youyu-product, youyu-order, youyu-seckill, youyu-ai
前端:       youyu-web/youyu-admin
```

每个业务服务标准结构：`*-api`（接口定义）→ `*-impl`（业务实现）→ `*-bootstrap`（启动入口）→ `*-sdk`（客户端封装）

## 快速开始

```bash
# 1. 启动依赖：Nacos → Redis → RocketMQ → MySQL（执行各模块 sql/init-*.sql）

# 2. 全量编译（必须从根目录执行）
mvn clean install -DskipTests

# 3. 按顺序启动
mvn spring-boot:run -pl youyu-gateway/youyu-gateway-bootstrap
mvn spring-boot:run -pl youyu-auth/youyu-auth-bootstrap
# ...其他业务服务
```

> 注意：必须使用 JDK 25，低版本无法编译。

## 文档

全部文档统一存放在 [docs/](./docs/README.md)，入口：[docs/README.md](./docs/README.md)

- [架构](./docs/架构/项目知识库总览.md) - 项目概览、技术栈、DDD 分层
- [开发规范](./docs/规范/开发规范.md) - 命名、异常、安全、Code Review 清单
- [框架组件](./docs/框架组件/MQ消息补偿.md) - MQ 可靠发送、缓存同步、限流熔断等
- [操作日志](./docs/服务文档/公共基础服务/操作日志.md) - 管理端审计日志：basics 能力，显式发布 + Feign 同步落库
- [服务文档](./docs/服务文档/) - 各业务后端服务模块结构与接口说明
- [前端文档](./docs/前端文档/) - Web 前端（youyu-web）说明
- [待办清单](./docs/待办清单.md) - 功能开发状态核对

## 配置

Nacos 配置中心文件位于 `nacos-config/` 目录，日志输出到 `logs/` 目录。
