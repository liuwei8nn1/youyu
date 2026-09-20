# 启动与运维 - Agent 速查

> 需要启动项目、跑服务、排查环境问题时读取。

## 核心命令

```bash
# 全量编译（必须从根目录执行）
mvn clean install -DskipTests

# 编译单个服务（需先编译基础设施层）
mvn clean install -pl youyu-auth -am -DskipTests

# 启动单个服务的 bootstrap 模块
mvn spring-boot:run -pl youyu-auth/youyu-auth-bootstrap
```

## 启动依赖顺序

1. Nacos（配置中心 + 注册中心）
2. Redis
3. RocketMQ
4. MySQL（执行各模块 `sql/init-*.sql`）
5. youyu-gateway-bootstrap
6. youyu-auth-bootstrap
7. 其他业务服务

## 模块架构

```
基础设施层: youyu-common → youyu-framework → youyu-starter
公共服务层: youyu-basics（file + notification）
网关服务:   youyu-gateway
业务服务层: youyu-auth, youyu-user, youyu-product, youyu-order, youyu-seckill, youyu-ai
```

每个业务服务标准结构：`*-api`（接口定义） → `*-impl`（业务实现） → `*-bootstrap`（启动入口） → `*-sdk`（客户端封装）

## 数据库管理

每个模块独立管理 SQL 脚本，位于 `模块/sql/init-*.sql`。执行顺序：auth → user → product → order → seckill。

## 配置与日志

- Nacos 配置文件位于 `nacos-config/` 目录
- 日志输出到 `logs/` 目录
- 本地开发可在 `application-dev.yml` 中禁用 RocketMQ consumer 加速启动

## 常见坑

- 新增服务后必须在根 pom.xml 的 `<modules>` 中注册
- bootstrap 模块打包为可执行 JAR，其他模块为普通 JAR
- 服务间调用通过 Feign + SDK，禁止直接依赖其他服务的 impl 模块
- `@Value` 必须设置默认值，否则启动可能失败