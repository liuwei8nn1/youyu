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

# 一键起本地依赖（PostgreSQL / Redis / RocketMQ / Nacos）
docker compose up -d
```

## 启动依赖顺序

依赖可直接用根目录 `docker-compose.yml` 一键起；PostgreSQL 首次启动会自动按顺序执行 `00-init-db.sql` 与各服务 `init-*.sql`。
手动启动时按以下顺序：

1. Nacos（配置中心 + 注册中心）
2. Redis
3. RocketMQ
4. PostgreSQL（执行 `youyu-framework/sql/00-init-db.sql` 与各模块 `sql/init-*.sql`）
5. youyu-gateway-bootstrap
6. youyu-auth-bootstrap
7. 其他业务服务

### dev 最小启动（不依赖 Nacos / RocketMQ）

dev profile 已关闭 Nacos 注册与配置，MQ 走 `redis_stream`。启动前确认能连接 PostgreSQL 和 Redis。
各服务的 `application-dev.yml` 默认指向 `192.168.188.2`（5432 / 6379），可通过 `DB_URL`（完整 JDBC 地址）、`REDIS_HOST` 和 `REDIS_PORT` 覆盖。直接运行 JAR 时，按需向进程注入 `DB_USERNAME`、`DB_PASSWORD`、`REDIS_PASSWORD`。
Nacos / RocketMQ 仅在切到其它 profile 或验证真实 Broker 时才需要。

```bash
# 1) 全量构建
mvn clean install -DskipTests

# 2) 在仓库根目录分别启动所需服务，每条命令使用独立终端。体验 AI 助理时也要启动 ai
java -jar youyu-basics/youyu-basics-bootstrap/target/youyu-basics-bootstrap.jar
java -jar youyu-auth/youyu-auth-bootstrap/target/youyu-auth-bootstrap.jar
java -jar youyu-user/youyu-user-bootstrap/target/youyu-user-bootstrap.jar
java -jar youyu-product/youyu-product-bootstrap/target/youyu-product-bootstrap.jar
java -jar youyu-order/youyu-order-bootstrap/target/youyu-order-bootstrap.jar
java -jar youyu-seckill/youyu-seckill-bootstrap/target/youyu-seckill-bootstrap.jar
java -jar youyu-gateway/youyu-gateway-bootstrap/target/youyu-gateway-bootstrap.jar
java -jar youyu-ai/youyu-ai-bootstrap/target/youyu-ai-bootstrap.jar

# 3) 在仓库根目录另开终端，分别启动管理后台和 C 端商城
npm --prefix youyu-web/youyu-admin run dev
npm --prefix youyu-web/youyu-mall run dev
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
| 9010 | ai |
| 3000 | admin 前端（dev） |
| 3100 | mall 前端（dev） |

**验证 AI 入口**　访问 `http://localhost:9010/actuator/health/readiness` 检查进程是否就绪。在管理后台「平台运营 → AI 模型配置」检查提供商和模型，再到 `http://localhost:3100/#/ai` 登录体验。就绪探针不验证上游模型能否生成回答。

**Windows 下页面可访问但 `jps -l` 为空**　先用 `netstat -ano | findstr :9010` 找到监听行的 PID，再用 `Get-Process -Id <PID>` 核实进程。使用有权访问该进程的账号执行 `jcmd <PID> VM.flags -all | Select-String PerfDisableSharedMem`。若值为 `true`，JVM 未共享性能数据，`jps` 可能看不到它。检查运行账号对临时目录的访问权限，确保服务和诊断工具使用同一可读写的临时目录。

秒杀库存不在 SQL 里初始化：首次读取活动时会按活动配置自动预热到 Redis
（`getCachedActivity` → `initStockIfAbsent`），Redis 被清空后无需手工补库存。

### 全栈容器化（可选）

7 个后端服务都有 `*-bootstrap/Dockerfile`（镜像直接 COPY 已构建的 JAR，不在镜像内编译）；
两个前端 `youyu-web/*/Dockerfile` 使用多阶段构建，Vite 产物交给 nginx，并把 `/api` 反代到网关。
叠加 `docker-compose.app.yml` 可一条命令起全栈。

```bash
# 1) 先构建 JAR（后端镜像依赖 target 下的可执行 JAR）
mvn clean install -DskipTests

# 2) 中间件 + 7 个后端 + 2 个前端
docker compose -f docker-compose.yml -f docker-compose.app.yml \
  up -d --build postgres redis youyu-basics youyu-auth youyu-user \
  youyu-product youyu-order youyu-seckill youyu-gateway youyu-admin youyu-mall

# 3) 访问
#    http://localhost:3000   管理后台
#    http://localhost:3100   C 端商城

# 停止（保留数据卷）
docker compose -f docker-compose.yml -f docker-compose.app.yml down
```

要点：

- 容器里跑的是 **dev profile**，DB/Redis 指向 compose 的 `postgres` / `redis`，MQ 走 Redis Stream
- 服务间 Feign 地址通过 `SPRING_APPLICATION_JSON` 注入为容器名；网关路由的 host 通过
  `AUTH_HOST` / `USER_HOST` / `PRODUCT_HOST` / `ORDER_HOST` / `SECKILL_HOST` / `BASICS_HOST` 注入
  （dev 默认仍是 `localhost`，本机 `java -jar` 启动方式不受影响）
- 前端 nginx 把 `/api` 反代到 `youyu-gateway:9006`，浏览器同源访问，不依赖 CORS；签名标识在构建期
  通过 `VITE_APP_SIGN_APP_ID` / `VITE_APP_SIGN_SECRET` 注入，演示默认 `web-app` / `web-secret-key`
- 本机 5432 / 6379 已被占用时，容器 PG 映射在宿主机 5433；或停掉占用进程后复用宿主机：
  `DB_HOST=host.docker.internal REDIS_HOST=host.docker.internal docker compose -f docker-compose.app.yml up -d --build --no-deps ...`
- 首次构建镜像较慢；之后只改业务代码时需重新 `mvn install` + `--build`，只改前端则重新构建对应前端镜像
- 不提供额外启动脚本：先 `mvn install` 再 compose，两步由使用者执行；需要本机 JDK 25 + Maven

### 监控栈（可选）

Prometheus + Grafana 独立于业务栈，抓取各服务的 `/actuator/prometheus`；
配置与预置大盘在 `deploy/monitoring/`，编排文件在仓库根 `docker-compose.monitoring.yml`。

```bash
# 服务跑在宿主机（IDE）：只起监控
docker compose -f docker-compose.monitoring.yml up -d

# 全容器：与业务栈同一网络，按容器名抓
PROM_CONFIG=prometheus.docker.yml docker compose \
  -f docker-compose.yml -f docker-compose.app.yml -f docker-compose.monitoring.yml up -d
```

- Prometheus http://localhost:9090 ；Grafana http://localhost:3001（admin / admin），
  预置大盘「YouYu · 秒杀监控大盘」（Grafana → Dashboards → YouYu）；
  3000 被管理后台容器占用，所以 Grafana 用 3001
- 两种模式只差 targets：`prometheus.local.yml`（`host.docker.internal:900x`）/
  `prometheus.docker.yml`（容器名 `youyu-*:900x`）
- 给业务栈执行 `up` 时不要加 `--remove-orphans`，否则监控容器会被当孤儿删掉

### 健康探针与优雅停机

> 完整时间线、Deployment / preStop / 探针 YAML 片段与宽限期预算见
> [K8s 部署与优雅停机](../部署文档/K8s部署与优雅停机.md)。下面是速查要点。

优雅停机（`server.shutdown=graceful`）是 **Spring Boot 4 的默认值**（3.4 起由 `immediate` 改为 `graceful`）；
每阶段等待上限 starter 显式声明为 `spring.lifecycle.timeout-per-shutdown-phase=10s`（Boot 默认 30s）。
它只等待 **HTTP 在途请求**；`@Scheduled` / `@Async` 线程由 starter 默认值兜底（见下），
并保证等待之和小于 K8s 的 `terminationGracePeriodSeconds`。

探针、Prometheus 与 `serviceregistry` 端点由 starter 的
`RuntimeDefaultsEnvironmentPostProcessor` 统一兜底
（`management.endpoint.health.probes.enabled=true` +
`exposure.include=health,info,prometheus,serviceregistry`）；
网关不依赖 starter，已在 `youyu-gateway-bootstrap/src/main/resources/application.yml` 显式声明
（含 `serviceregistry`，`lifecycle.timeout-per-shutdown-phase` 同样为 10s）。

```http
GET  /actuator/health/liveness    # 进程活着：容器存活探针
GET  /actuator/health/readiness   # 可以接流量：滚动发布时先摘流量再退出
GET  /actuator/prometheus         # 指标抓取
GET  /actuator/serviceregistry    # 当前注册状态（业务服务与网关都暴露）
POST /actuator/serviceregistry    # body 传 DOWN → 调 NacosServiceRegistry.setStatus("DOWN")，即 deregister
```

> 端点 id 是 `serviceregistry`（**没有横线**），body 直接传 `DOWN`（`Content-Type: text/plain`）。
> 对 Nacos 只是 `deregister`（摘掉实例，不会把 `AutoServiceRegistration` 的 running 置 false），幂等；
> nacos-client 3.1.1 注销会先清本地注册信息，**不会被心跳复活**。
> **K8s preStop 就靠它主动摘流**：
> `curl -s -m 3 -X POST -H 'Content-Type: text/plain' -d DOWN http://127.0.0.1:8080/actuator/serviceregistry || true; sleep 20`。
> 这是写端点，不能暴露到公网：业务服务是 ClusterIP 且网关只转发 `/api/**`、`/f/**`，`/actuator/**` 不会出网关；
> **网关端口对外也暴露了该端点（preStop 要用），必须由 Ingress / Nginx 屏蔽 `/actuator/**`**。

停机摘流实际由 SCA 2025.1.0.0 的 `NacosGracefulShutdownDelegate` 完成：`ContextClosedEvent`
（早于 SmartLifecycle 停止）时调 `NacosAutoServiceRegistration.stop()` 从 Nacos 注销（preStop 已摘过则幂等），
再等 `spring.cloud.nacos.discovery.graceful-shutdown-wait-time` 让订阅端刷新，之后才进入
Boot 的 graceful 停止接收新请求。这个等待**保留 SCA 默认 10s**（starter 与网关都不覆盖，作为 preStop 摘流后的兜底）。
framework 的 `ShutdownDrainLifecycle` 是同一顺序的兜底
（最高 phase 调 `stop()` + 等 `youyu.discovery.shutdown-drain-millis`），但 SCA 已先 `stop()`
时它见 `isRunning()==false` 直接跳过——**`shutdown-drain-millis` 不生效**。注销失败只记日志、不阻断停机。
`terminationGracePeriodSeconds` 要大于 preStop（20s）+ SCA 默认等待（10s）+ graceful（10s）+ 线程池/定时任务（10s+10s）= 60s，
宽限期给 75~90s（建议 90s）。多个池的等待是串行相加的。

其他线程的停机行为（停机等待默认值由 starter 的
`RuntimeDefaultsEnvironmentPostProcessor` 写死，可被 application.yml / Nacos 覆盖；
线程池不自动注册，示例见 `nacos-config/thread-pool-example.yaml`）：

- **动态线程池**（`youyu.thread-pool`）：显式配置后，注册时已设置
  `waitForTasksToCompleteOnShutdown=true` + `awaitTerminationSeconds`（默认 10s，
  可用 `await-termination-seconds` 覆盖），会等当前任务最多 10s；这一段在 Bean 销毁阶段
  执行，排在 Web graceful 之后。多个池是逐个销毁的，等待时间相加。
- **`@Scheduled`**：不归 graceful 管。starter 内置默认值
  `spring.task.scheduling.shutdown.await-termination=true` +
  `await-termination-period=10s`，停机时最多等正在执行的任务 10s，超时中断。
  MQ 补偿（fixedRate）和文件清理（日 cron、分批 + 分布式锁）都可重入，中断后下轮继续；
  如果某服务有必须跑完的长任务，在该服务配置里把 period 调大，并计入 K8s 总预算。
- **`@Async`**：项目当前没有启用 `@EnableAsync`。启用后不写名字会走 Boot 的
  `applicationTaskExecutor`；虚拟线程开启时它是 `SimpleAsyncTaskExecutor`（虚拟线程）。
  要用动态池，就显式配置 `youyu.thread-pool.pools.*`（参考
  `nacos-config/thread-pool-example.yaml`），并写 `@Async("asyncExecutor")` 或自定义
  `AsyncConfigurer`。`primary` 只影响按类型注入，不影响 `@Async` 的默认执行器。
  `spring.task.execution.shutdown` 的 10s 只对平台执行器生效；虚拟执行器的收尾等待用
  `SimpleAsyncTaskExecutorCustomizer` 的 `taskTerminationTimeout`。

> K8s 删 Pod 是「preStop → SIGTERM → 等 `terminationGracePeriodSeconds`（默认 30s）→ SIGKILL」，
> 与 Spring 的 graceful 上限（10s）不是同一个计时器。preStop 必须自己摘流
> （`curl ... /actuator/serviceregistry` 传 `DOWN` + `sleep 20`，都计入宽限期），
> 宽限期要设得比应用侧总等待更长（默认总和 60s → 给 75~90s，建议 90s）。

生产（prod）的 `spring.config.import` 只有 `common-xxl-job.yaml` 是 `optional:`，
其余关键配置缺失会直接启动失败——避免带着本地默认值（如文件落到容器本地目录）静默运行。

## 数据库管理

每个模块独立管理 SQL 脚本，位于 `模块/sql/init-*.sql`。完整顺序、种子账号与清库步骤见 [部署与初始化](../部署文档/部署与初始化.md)。

执行顺序：auth → user → product → order → seckill → basics（`init-file.sql` → `init-oper-log.sql` → `init-message.sql` → `init-meta.sql`）→ `youyu-ai/sql/init-ai.sql`（可选）。10 个脚本全部建在 `youyu_db`，`youyu_ai` 独立库已废弃。

所有 `init-*.sql` 只做 `CREATE TABLE IF NOT EXISTS`，开头的 `DROP TABLE` 全部注释掉（避免误跑清库，也意味着重跑不会更新表结构）。非空库上重跑会撞种子主键，重来一律先 `DROP DATABASE youyu_db` 再全套执行。

**账号与组织**：8 个种子账号密码均为 `Admin123`（`platform_admin` / `platform_operator` / `platform_dev` / `merchant_owner` / `merchant_admin` / `merchant_staff` / `youpin_owner` / `customer01`）。员工、岗位、部门都在 `youyu-user/sql/init-user.sql`。

> 种子数据必须满足 `yy_employee.id = yy_user_identity.user_id`。新增员工时后端先落员工拿自增主键，再用它建身份；种子若错位，新员工 `userId` 会与既有身份重叠。

## 登录后自检

```http
# 当前登录者的菜单树与权限码（前端路由、菜单、按钮都靠它俩）
# 服务端从 JWT 取 userId/userType，不接受前端传别人的 id
GET /api/auth/role-permission/getUserMenus
GET /api/auth/role-permission/getMyPermissions

# 枚举元数据：key 小驼峰且大小写敏感，写成 MenuType 会静默返回空
GET /api/auth/common/enums?types=menuType,userType,enableStatus,roleScope
GET /api/user/common/enums?types=enableStatus

# 员工 / 岗位 / 部门（分页参数 page / pageSize）
GET /api/user/employee/list?page=1&pageSize=10
GET /api/user/post/list?page=1&pageSize=10
GET /api/user/dept/tree

# 角色与菜单维护（STAFF 身份才可达）
GET /api/auth/role-permission/rolesPage?page=1&pageSize=10
GET /api/auth/role-permission/assignable
GET /api/auth/role-permission/menusAll

# 平台配置商户功能权限（仅平台员工）
GET /api/auth/merchant-menu/menus?merchantId=1
GET /api/auth/merchant-menu/configurable
```

网关分级：`/api/auth/role-permission/**`、`/api/auth/user-role/**`、`/api/auth/merchant-menu/**` 要求 STAFF 身份；其余 `/api/auth/**` 与 `/api/user/**` 只需登录，写权限由方法级 `@Permission` 校验。

## 配置与日志

- Nacos 配置文件位于 `nacos-config/` 目录
- 日志输出到 `logs/` 目录
- 本地开发可在 `application-dev.yml` 中禁用 RocketMQ consumer 加速启动

## API 文档（Knife4j）

- dev：网关聚合入口 `http://localhost:9006/doc.html`（需各业务服务已启动）；
  也可以直连各服务的 `/doc.html`
- 开关分层：dev 在 `application-dev.yml` 打开；测试环境在 Nacos 改
  `knife4j.gateway.enabled`；prod 保持关闭（各服务 `springdoc.api-docs.enabled=false`）
- 聚合配置在 `nacos-config/gateway-knife4j.yaml`（Nacos 用）与网关 bootstrap 的
  `gateway-knife4j.yaml`（dev classpath 导入），两份需同步

## 必须注入的环境变量

`application-dev.yml` 里多的是本机硬编码值；**prod 一律靠环境变量**，yml 里的缺省值只是占位
（如 `${DB_HOST:prod-db-server}`），不能当可用值。

| 类别 | 变量 | 说明 |
|------|------|------|
| Nacos | `NACOS_SERVER_ADDR` / `NACOS_NAMESPACE` / `NACOS_GROUP` | 8 个服务都要，namespace 形如 `youyu-cloud_prod` |
| 数据库 | `DB_HOST` / `DB_USERNAME` / `DB_PASSWORD` | 见 `nacos-config/common-db.yaml` |
| 缓存 | `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | 见 `nacos-config/common-redis.yaml` |
| 鉴权 | `JWT_SECRET` / `JWT_ACCESS_TOKEN_TTL` / `JWT_REFRESH_TOKEN_TTL` | `JWT_SECRET` 生产必须覆盖 |
| 登录策略 | `LOGIN_MODE` | `MULTI` / `SINGLE` / `MAX:n` |
| 验签 | `WEB_APP_SECRET` / `IOS_APP_SECRET` | 网关验签密钥；前端构建时注入同一值，业务服务无需配置 |
| 文件 | `FILE_TOKEN_SECRET` | 下载令牌签名；**basics 缺失即启动失败**（无默认值） |
| MQ | `ROCKETMQ_NAME_SERVER` | |
| 限流 | `SENTINEL_DASHBOARD` / `SENTINEL_CLIENT_PORT` | |
| 配置加密 | `CONFIG_ENCRYPT_KEY` | 代码里 `System.getenv` 读，**不在任何 yml**；不注入会落到兜底密钥 |
| AI | `YOUYU_CRYPTO_MASTER_KEY` | AI 提供商密钥的字段加密主密钥，须与库内密文匹配。各提供商的 API Key 在管理后台「平台运营 → AI 模型配置」维护 |

换机器 / 换 AI 工具时照这张表配一遍即可。为什么不提交 `.env`、样板怎么放，见根目录 `AGENTS.md` 的「可携带资产」。

## 配置加密（上线必做）

敏感配置（数据库密码、`jwt.secret`、第三方 key）以 `yy-encr:` 密文存放，启动自动解密。
机制与注意事项见 [配置中心加密](../框架组件/配置中心加密.md)，这里只列运维动作。

```bash
# 生成密文：先看输出的「密钥来源」，再复制密文
CONFIG_ENCRYPT_KEY='生产密钥' java -cp youyu-framework/target/classes \
     com.youyu.framework.security.config.ConfigPropertyEncryptor '明文'

# 反向校验：确认这段密文能否被当前密钥解开（不一致会报 AEADBadTagException）
CONFIG_ENCRYPT_KEY='生产密钥' java -cp youyu-framework/target/classes \
     com.youyu.framework.security.config.ConfigPropertyEncryptor -d 'yy-encr:...'
```

- 生产必须注入 `CONFIG_ENCRYPT_KEY`（环境变量）或 `-Dconfig.encrypt.key`；两者都没有时静默用源码里的
  兜底密钥 `youyu-local-dev-key`，用它加密的密文拿到生产**必然解不开**
- 密钥不一致 / 密文被篡改 → **启动直接失败**（fail-closed），不会带病运行，这是期望行为
- 验证是否真生效：**不能只看「启动成功」**。数据源是懒加载的，要触发一次查询，看到
  `HikariPool-1 - Added connection` 才算过（密文没解开时 PostgreSQL 会拿 `yy-encr:...` 当用户名）
- 本地 dev 保持明文即可；密文的意义在 Nacos 与 Git 历史，不在本地文件

## 常见坑

- 新增服务后必须在根 pom.xml 的 `<modules>` 中注册
- bootstrap 模块打包为可执行 JAR，其他模块为普通 JAR
- 服务间调用通过 Feign + SDK，禁止直接依赖其他服务的 impl 模块
- `@Value` 必须设置默认值，否则启动可能失败
- 枚举接口的 `types` 必须用小驼峰 key（`menuType` / `userType` / `enableStatus` / `roleScope`），`EnumRegistry` 精确匹配，大小写错了不报错但返回空
- `merchant_id` 条件由租户插件（`MerchantTenantLineHandler`）在 SQL 层加，业务侧再手动 `eq(merchant_id)` 属重复过滤（两条件不一致时会静默查不到）
- 类上写了 `@Permission` 不代表方法生效：只要类里有任一个方法级注解，类级就不再生效，必须逐方法显式标注
- 角色变更后需清权限缓存，靠 `CacheSyncPublisher.publishCacheClean("auth","permission", userId+":"+userType)`，且必须在事务提交后发
- 网关路由有两份：`application-dev.yml`（本地）与 `nacos-config/gateway-service.yaml`（Nacos），改一处必须同步另一处
- 浏览器 POST 会带 `Origin`：`youyu.cors.allowed-origins` 未包含前端地址时 `CorsWebFilter` 直接 403，
  而且请求**不会出现在网关访问日志**（CORS 过滤先于网关全局过滤器）。dev 已在网关
  `application-dev.yml` 配好 `localhost:3000`（admin）与 `localhost:3100`（mall）；换端口要同步改
