# YouYu · Java 微服务脚手架

基于 **Java 25 + Spring Boot 4 + Spring Cloud 2025 + Spring Cloud Alibaba** 的微服务脚手架，采用 DDD 分层，内置一条可运行的 C 端商城闭环（商品 → 登录 → 下单 → Mock 支付 → 秒杀）。

> 认证、权限、多租户数据边界、网关签名、可靠 MQ、缓存一致性、秒杀防超卖均按生产约束实现，并保留一条可运行的 C 端商城闭环。

## 演示

### C 端商城（`youyu-mall`）

| 首页 | 商品详情 | 秒杀 |
|:---:|:---:|:---:|
| ![商城首页](./docs/assets/screenshots/mall-home.png) | ![商品详情](./docs/assets/screenshots/mall-product.png) | ![秒杀页](./docs/assets/screenshots/mall-seckill.png) |

| 订单结果（Mock 支付成功） | 我的 | 登录 |
|:---:|:---:|:---:|
| ![订单结果](./docs/assets/screenshots/mall-order-paid.png) | ![我的](./docs/assets/screenshots/mall-profile.png) | ![登录](./docs/assets/screenshots/mall-login.png) |

### 管理后台（`youyu-admin`）

| 登录 | Dashboard | 商品管理 |
|:---:|:---:|:---:|
| ![管理端登录](./docs/assets/screenshots/admin-login.png) | ![Dashboard](./docs/assets/screenshots/admin-dashboard.png) | ![商品管理](./docs/assets/screenshots/admin-product.png) |

| 秒杀活动 | 订单管理 |
|:---:|:---:|
| ![秒杀活动](./docs/assets/screenshots/admin-seckill.png) | ![订单管理](./docs/assets/screenshots/admin-order.png) |

> 演示 GIF（30 秒：登录 → 商品 → 下单 → Mock 支付 → 秒杀）待补，计划放在 `docs/assets/demo/demo.gif`。

## 核心能力

| 能力 | 说明 |
|---|---|
| 认证与登录安全 | JWT access/refresh、HttpOnly Cookie、设备管理、强制改密、密码历史、登录日志、在线用户 |
| 权限模型 | 顾客 / 员工双身份，角色 → 菜单 → 按钮权限，平台与商户两套视角，含防提权规则 |
| 多租户隔离 | `merchantId` 数据边界下沉到仓储层，业务代码不手写租户过滤 |
| 网关横切 | 路由、JWT 校验、HMAC-SHA256 请求签名、响应 AES-GCM 加密、限流、CORS |
| 可靠 MQ | RocketMQ / Redis Stream 双后端，重试、死信、补偿、消费幂等，dev 零中间件依赖 |
| 缓存一致性 | 多级缓存 + 跨实例失效广播，权限/角色变更后主动清缓存 |
| 秒杀链路 | Lua 原子扣库存防超卖、限购 TTL、MQ 削峰异步建单、排队轮询、超时回补 |
| 订单与 Mock 支付 | 条件更新保证支付/超时并发安全，库存流水可按订单对账 |
| 文件与消息 | 上传 / 下载令牌 / 短链 / 异步导出 / 公告 / 站内信 |
| 安全配置 | Nacos 配置加密（`yy-encr:`）、数据库字段加密、密钥全部走环境变量 |
| 可观测性 | JSON 日志 + TraceId 贯穿 + Prometheus 指标 + 企业微信/钉钉告警 |
| AI 能力 | 多模型接入示例（通义 / 智谱 / DeepSeek 等，按需启用） |

能力 → 代码位置 → 文档 → 演示入口的完整矩阵见 [docs/README.md](./docs/README.md)；业务闭环现状见[订单服务](./docs/服务文档/订单服务/模块结构.md)与[秒杀服务](./docs/服务文档/秒杀服务/模块结构.md)模块结构。

## 架构

### 系统上下文

```mermaid
flowchart LR
    subgraph Clients["前端"]
        ADMIN["youyu-admin 管理后台<br/>Vue 3 + Element Plus"]
        MALL["youyu-mall C 端商城<br/>Vue 3 H5"]
    end

    GW["youyu-gateway<br/>路由 / JWT / 验签 / 限流 / CORS"]

    subgraph Services["业务服务"]
        AUTH["auth 认证授权"]
        USER["user 用户与组织"]
        PRODUCT["product 商品"]
        ORDER["order 订单与支付"]
        SECKILL["seckill 秒杀"]
        BASICS["basics 文件 / 消息 / 日志"]
        AI["ai 多模型"]
    end

    subgraph Infra["中间件"]
        PGDB[("PostgreSQL + pgvector")]
        REDIS[("Redis")]
        MQ[("RocketMQ / Redis Stream")]
        NACOS[("Nacos（非 dev）")]
    end

    ADMIN -->|"/api/*"| GW
    MALL -->|"/api/*"| GW
    GW --> AUTH & USER & PRODUCT & ORDER & SECKILL & BASICS & AI
    AUTH & USER & PRODUCT & ORDER & SECKILL & BASICS & AI --> PGDB
    AUTH & USER & PRODUCT & ORDER & SECKILL & BASICS --> REDIS
    ORDER & SECKILL --> MQ
    GW -.->|"注册 / 配置"| NACOS
```

### 服务分层

```mermaid
flowchart TB
    subgraph Frontend["前端"]
        A1["youyu-admin"]
        A2["youyu-mall"]
    end

    GW["youyu-gateway<br/>Spring Cloud Gateway"]

    subgraph Business["业务服务（每个服务四模块）"]
        B1["auth-api → auth-impl → auth-bootstrap → auth-sdk"]
        B2["user / product / order / seckill 同构"]
    end

    subgraph Platform["公共能力"]
        C1["youyu-basics<br/>文件 / 消息 / 操作日志"]
        C2["youyu-starter<br/>自动装配"]
        C3["youyu-framework<br/>安全 / MQ / 缓存 / 数据源 / 日志"]
        C4["youyu-common<br/>共享契约 / 工具 / 异常 / i18n"]
    end

    A1 & A2 --> GW --> Business
    Business --> C1 & C2
    C2 --> C3 --> C4
    C1 --> C3
```

### 关键链路

**秒杀：Lua 扣库存 → MQ 异步建单 → 轮询 → 支付**

```mermaid
sequenceDiagram
    autonumber
    participant C as C 端 mall
    participant G as Gateway
    participant S as seckill
    participant R as Redis
    participant MQ as MQ
    participant O as order
    participant P as product
    participant DB as PostgreSQL

    C->>G: POST /api/seckill/seckill（签名）
    G->>S: 校验 JWT 后转发
    S->>S: 校验活动时间 / 地址归属
    S->>R: Lua 原子扣库存 + 记限购（防超卖）
    S->>MQ: 发送秒杀建单消息
    S-->>C: 返回 orderId（排队中）
    MQ->>O: SeckillOrderConsumer 消费
    O->>P: 扣商品库存
    P->>DB: 写库存流水（幂等）
    O->>DB: 落订单（待支付）
    C->>G: 轮询 GET /api/orders/detail
    C->>G: POST /api/orders/pay（Mock）
    O->>DB: condition: WHERE status=0 更新为已支付
    Note over O,DB: 超时任务只取消 status=0，不会覆盖已支付订单
```

**普通下单 + Mock 支付**

```mermaid
sequenceDiagram
    autonumber
    participant C as C 端 mall
    participant G as Gateway
    participant O as order
    participant P as product
    participant DB as PostgreSQL

    C->>G: POST /api/orders/create
    G->>O: 登录态转发
    O->>P: 扣库存（订单号先于扣减生成）
    P->>DB: 写库存流水
    O->>DB: 落订单 status=0
    O-->>C: OrderVO
    C->>G: POST /api/orders/pay?orderId=
    G->>O: 转发
    alt 订单号尾数为奇数
        O->>DB: UPDATE ... WHERE status=0
        O-->>C: success=true（已支付）
    else 尾数为偶数
        O-->>C: success=false（保持待支付，超时自动取消）
    end
```

**登录与刷新**

```mermaid
sequenceDiagram
    autonumber
    participant C as 前端
    participant G as Gateway
    participant A as auth
    participant R as Redis

    C->>G: POST /api/auth/sso/login（签名）
    G->>A: 验签通过，注入客户端场景与响应加密密钥
    A->>R: 登录态 / 设备 / 在线用户
    A-->>C: accessToken（AES-GCM 加密响应）+ HttpOnly refresh cookie
    C->>G: 业务请求（Bearer + YY-* 签名）
    G->>G: JWT 校验 + 黑名单
    Note over C,G: access token 过期返回 401，前端用 refresh cookie 换新 token 并重试原请求
```

## 快速开始

> dev profile 已关闭 Nacos，MQ 走 Redis Stream，**本机只需 PostgreSQL(5432) + Redis(6379)**。

```bash
# 1. 启动依赖：PostgreSQL + Redis（Nacos / RocketMQ 仅其它 profile 需要）
#    也可用根目录 docker compose up -d 起中间件；PostgreSQL 首次启动按序执行各模块 sql/init-*.sql

# 2. 全量编译（必须从根目录执行）
mvn clean install -DskipTests

# 3. 启动服务（bootstrap 打包为可执行 JAR，默认 dev）
java -jar youyu-basics/youyu-basics-bootstrap/target/youyu-basics-bootstrap.jar
java -jar youyu-auth/youyu-auth-bootstrap/target/youyu-auth-bootstrap.jar
java -jar youyu-user/youyu-user-bootstrap/target/youyu-user-bootstrap.jar
java -jar youyu-product/youyu-product-bootstrap/target/youyu-product-bootstrap.jar
java -jar youyu-order/youyu-order-bootstrap/target/youyu-order-bootstrap.jar
java -jar youyu-seckill/youyu-seckill-bootstrap/target/youyu-seckill-bootstrap.jar
java -jar youyu-gateway/youyu-gateway-bootstrap/target/youyu-gateway-bootstrap.jar

# 4. 前端（可选）
cd youyu-web/youyu-mall && npm run dev      # http://localhost:3100
cd youyu-web/youyu-admin && npm run dev     # http://localhost:3000
```

| 端口 | 服务 |
|------|------|
| 9000 | basics |
| 9001 | auth |
| 9002 | order |
| 9003 | product |
| 9004 | seckill |
| 9005 | user |
| 9006 | gateway（对外入口） |
| 3000 | admin 前端 |
| 3100 | mall 前端 |

> 必须使用 JDK 25。接口文档聚合入口：`http://localhost:9006/doc.html`（需各服务已启动）。
> 秒杀库存首次读取活动时自动预热到 Redis，Redis 清空后无需手工补库存。

### 全栈容器化（可选）

7 个后端服务带 `*-bootstrap/Dockerfile`，两个前端带多阶段构建（Vite + nginx，`/api` 反代网关）：

```bash
mvn clean install -DskipTests
docker compose -f docker-compose.yml -f docker-compose.app.yml \
  up -d --build postgres redis youyu-basics youyu-auth youyu-user \
  youyu-product youyu-order youyu-seckill youyu-gateway youyu-admin youyu-mall
```

启动后访问 `http://localhost:3000`（管理后台）与 `http://localhost:3100`（商城）。
容器内跑 dev profile，DB/Redis 指向 compose 服务，服务间地址自动注入。
不提供额外启动脚本：上面两条命令由使用者自行执行；首次构建需要本机 JDK 25 + Maven，之后可复用镜像直接 `up -d`。
本机 5432（ServBay PostgreSQL）/6379 被占用时，容器 PG 映射到 5433；或停本机中间件后用 `DB_HOST=host.docker.internal REDIS_HOST=host.docker.internal` 复用宿主机。


## Demo 账号

种子账号密码统一为 `Admin123`。

| 账号 | 身份 | 用途 |
|------|------|------|
| `customer01` | 顾客 | C 端登录、下单、秒杀、Mock 支付 |
| `platform_admin` | 平台员工 | 管理后台全量视角 |
| `platform_operator` / `platform_dev` | 平台员工 | 不同权限组合演示 |
| `merchant_owner` / `merchant_admin` / `merchant_staff` | 商户员工 | 商户数据边界与角色差异 |
| `youpin_owner` | 商户所有者 | 第二个商户演示 |

## 模块结构

```
基础设施: youyu-common → youyu-framework → youyu-starter
公共服务: youyu-basics（file + notification + oper-log）
网关:     youyu-gateway
业务服务: youyu-auth / youyu-user / youyu-product / youyu-order / youyu-seckill / youyu-ai
前端:     youyu-web/youyu-admin（管理后台）、youyu-web/youyu-mall（C 端商城）
```

每个业务服务标准结构：`*-api`（接口契约）→ `*-impl`（领域与实现）→ `*-bootstrap`（启动入口）→ `*-sdk`（客户端封装）。

## 文档

全部文档统一存放在 [docs/](./docs/README.md)，入口：[docs/README.md](./docs/README.md)。

- [项目知识库总览](./docs/架构/项目知识库总览.md) - 项目概览、技术栈、DDD 分层
- [启动与运维](./docs/agents/AGENTS-启动运维.md) - 本地启动、端口、必填环境变量、常见坑
- [开发规范](./docs/规范/开发规范.md) - 命名、异常、分层、Code Review 清单
- [框架组件](./docs/README.md) - MQ、缓存同步、限流、文件、导出等 20 余篇
- [服务文档](./docs/服务文档/) - 各业务服务模块结构与接口说明
- [待办清单](./docs/待办清单.md) - 尚未完成的事项

## 技术栈

Java 25 · Spring Boot 4 · Spring Cloud 2025 · Spring Cloud Alibaba 2025 · MyBatis-Plus · PostgreSQL 19 + pgvector · Redis / Redisson · RocketMQ / Redis Stream · Nacos · Sentinel · Knife4j · Vue 3 · Vite · Element Plus · Pinia
