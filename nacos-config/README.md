# Nacos 配置中心备份

本目录是 Nacos 配置的**本地备份**，用于参考和版本管理。

## 约定：文件名 = Data ID

Nacos 的 Data ID 由各服务 `spring.config.import` 决定，统一是 `*.yaml`。
本目录**文件名必须与 Data ID 完全一致**（含扩展名），这样看到文件名就知道它在 Nacos 上叫什么，
排查时不需要再做一次「文件名 → Data ID」的换算。

```
nacos-config/
├── common-db.yaml            # 公共：数据源
├── common-redis.yaml         # 公共：Redis
├── common-rocketmq.yaml      # 公共：RocketMQ
├── common-sentinel.yaml      # 公共：Sentinel 传输层 / 控制台地址
├── common-xxl-job.yaml       # 公共：xxl-job 调度（按需导入即启用）
├── common-jwt.yaml           # 公共：JWT 密钥与 Token 有效期（auth 签发 + gateway 校验）
├── thread-pool-example.yaml  # 示例：线程池显式配置，不默认导入
├── gateway-sentinel.yaml     # 网关专属：Sentinel 网关数据源
├── gateway-knife4j.yaml      # 网关专属：Knife4j 文档聚合（默认关闭，测试环境按需开启）
├── ai-service.yaml           # ai 服务专属
├── gateway-service.yaml      # gateway 服务专属：生产路由表
├── order-service.yaml        # order 服务专属（占位）
├── product-service.yaml      # product 服务专属（占位）
└── youyu-seckill.yaml        # seckill 服务专属（占位）
```

> `youyu-seckill` 是 seckill 服务的 `spring.application.name`（不是 `seckill-service`），
> 所以它的 Data ID 就是 `youyu-seckill.yaml`，网关 `lb://` 目标也是这个名字。
>
> `thread-pool-example.yaml` 是**示例**，不被任何服务默认 import，也不参与启动；
> 需要动态线程池的服务把内容合并到自己的 Data ID，或单独 import。

## 谁导入了什么

各服务只在连 Nacos 的 profile 里导入配置；`dev` 全部不连 Nacos（见文末）。

| 服务 | 导入位置 | 导入的 Data ID |
|------|----------|----------------|
| `auth-service` | `application-prod.yml` | `common-db`、`common-redis`、`common-sentinel`、`common-jwt`、`auth-service` |
| `user-service` | `application-prod.yml` | `common-db`、`common-redis`、`common-sentinel`、`optional:common-xxl-job`、`user-service` |
| `basics-service` | `application-prod.yml` | `common-db`、`common-redis`、`common-sentinel`、`optional:common-xxl-job`、`basics-service` |
| `gateway-service` | `application-prod.yml` | `common-redis`、`common-jwt`、`gateway-sentinel`、`gateway-service` |
| `order-service` | `application.yml`（dev 在 `application-dev.yml` 置空 import） | `common-db`、`common-redis`、`common-rocketmq`、`common-sentinel`、`optional:common-xxl-job`、`order-service` |
| `product-service` | `application.yml` | `common-db`、`common-redis`、`common-sentinel`、`product-service` |
| `youyu-seckill` | `application.yml` | `common-db`、`common-redis`、`common-rocketmq`、`common-sentinel`、`youyu-seckill` |
| `ai-service` | `application.yml` | `common-db`、`common-redis`、`common-sentinel`、`ai-service` |

没有 `optional:` 前缀的导入，Nacos 上缺这个 Data ID 时服务启动失败——这是有意的：
`common-jwt`、`common-db` 这类配置缺失就应该起不来，而不是带着默认值跑。
目前只有 `common-xxl-job` 保留 `optional:`（可选能力，未接入调度中心时用默认值关闭）。

## 备份覆盖情况

| Data ID | 本地备份 | 说明 |
|---------|----------|------|
| `common-db.yaml` / `common-redis.yaml` / `common-rocketmq.yaml` / `common-sentinel.yaml` / `common-xxl-job.yaml` / `common-jwt.yaml` | ✅ | 有备份 |
| `thread-pool-example.yaml` | ✅ | 示例，不默认导入 |
| `gateway-sentinel.yaml` / `gateway-service.yaml` / `ai-service.yaml` / `order-service.yaml` / `product-service.yaml` / `youyu-seckill.yaml` | ✅ | 有备份（后三个当前只有占位注释，以 Nacos 为准） |
| `auth-service.yaml` / `user-service.yaml` / `basics-service.yaml` | ➖ | 不做仓库备份：新环境用本目录（common-* + 各服务专属文件）即可搭建；需要现网内容时直接在 Nacos 控制台导出 |

> 已删除未接入的 `common-i18n.yaml`：它只有 `spring.web.locale: en`，且从未被任何服务 import，
> starter 已兜底 i18n 默认；需要默认语言时在具体服务配置里显式设置。
>
> `gateway-knife4j.yaml` 已按 knife4j 4.4.0 的正确键（`knife4j.gateway.routes`）重写，
> 默认 `enabled=false`：dev 由网关 `application-dev.yml` 从 classpath 导入并打开，
> 测试环境把对应开关改为 true 即可，prod 保持关闭。

## Nacos 连接信息

- **Server Address**: `127.0.0.1:8848`（环境变量 `NACOS_SERVER_ADDR`）
- **Namespace**: `youyu-cloud_${spring.profiles.active}`（环境变量 `NACOS_NAMESPACE` 作为前缀）
- **Group**: `DEFAULT_GROUP`（环境变量 `NACOS_GROUP`）
- **File Extension**: `yaml`

## 配置优先级

同一份配置在多个来源出现时，后导入的覆盖先导入的（`spring.config.import` 顺序即优先级）：

1. `common-jwt.yaml` —— 例外：故意放在最后，保证 auth 与 gateway 的密钥、TTL 一定一致，
   应用专属配置里的 `jwt.*` 不得覆盖它
2. `${spring.application.name}.yaml` —— 应用专属
3. `common-xxl-job.yaml` / `common-sentinel.yaml` / `common-rocketmq.yaml`
4. `common-redis.yaml` / `common-db.yaml`
5. `application-prod.yml` / `application.yml` 本地默认值（最低）

除 `common-jwt` 外，应用专属配置可以覆盖公共配置；反过来不成立。

## 本地开发不需要 Nacos

8 个服务的 `application-dev.yml` 都做了三件事，dev 启动不依赖 Nacos：

```yaml
spring:
  config:
    import: ""            # 清空 application.yml 里的 Nacos 导入
  cloud:
    nacos:
      config:
        enabled: false
      discovery:
        enabled: false
        register-enabled: false
```

`order` 额外用 `spring.autoconfigure.exclude` 排除了 Nacos / RocketMQ 自动配置，
属于双保险，不影响其他服务。

## 注意事项

1. **敏感信息**：密码、`JWT_SECRET` 等通过环境变量注入，仓库里只留 `${VAR}` 占位。
   `common-jwt.yaml` 的 `secret` 故意**不给默认值**，缺环境变量就启动失败。
2. **配置同步**：改 Nacos 后手动同步本目录；改本目录不会自动推到 Nacos。
3. **网关路由两份**：`gateway-service.yaml` 是 prod 路由表，
   `youyu-gateway-bootstrap/src/main/resources/application-dev.yml` 是 dev 路由表，
   增删路由时两份都要改，且 `lb://` 目标必须是 Nacos 实际注册名。
4. **扩展名**：Data ID 一律 `.yaml`，不要新增 `.yml` 备份，否则又会出现「文件名与 Data ID 对不上」。

## 校验

```bash
node nacos-config/check-gateway-routes.mjs  # 校验 dev / prod 两份路由的 id 与 Path 是否同步
```

> 不做 Nacos → 仓库的自动导出：需要现网配置内容时，直接在 Nacos 控制台导出/查看即可；
> 注意敏感值不要原样入库，用 `${ENV}` 占位替代。
