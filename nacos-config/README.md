# Nacos 配置中心备份

本目录包含 Nacos 配置中心的配置文件本地备份，用于参考和版本管理。

## 📁 目录结构

本目录是 Nacos 配置的**本地备份**，文件扩展名统一为 `.yml`。

```
nacos-config/
├── common-db.yml            # 数据库（数据源）
├── common-redis.yml         # Redis
├── common-rocketmq.yml      # RocketMQ
├── common-sentinel.yml      # Sentinel 传输层 / 控制台地址
├── common-xxl-job.yml       # xxl-job 调度（按需导入即启用）
├── common-jwt.yml           # JWT 密钥与 Token 有效期
├── common-i18n.yml          # 国际化 / Locale
├── gateway-sentinel.yml     # 网关专属：Sentinel 网关数据源
├── gateway-knife4j.yml      # 网关专属：Knife4j 文档聚合
├── youyu-gateway.yml        # 网关专属：路由表
├── youyu-ai.yml             # AI 服务专属
└── youyu-app.yml            # 预留（当前为空）
```

## ⚠️ Data ID 与文件名不一致

Nacos 里配置的 Data ID **取决于各服务 `application.yml` 的 `spring.config.import`**，
本目录的文件名只是本地备份名。两者目前**对不上**，排查配置问题时注意这点。

只有 5 个公共配置的 Data ID 能对上（`.yml` ↔ `.yaml` 只是扩展名差异）：

| Data ID（导入时用） | 本地备份 |
|---------------------|---------|
| `common-db.yaml` | `common-db.yml` |
| `common-redis.yaml` | `common-redis.yml` |
| `common-rocketmq.yaml` | `common-rocketmq.yml` |
| `common-sentinel.yaml` | `common-sentinel.yml` |
| `common-xxl-job.yaml` | `common-xxl-job.yml` |

**对不上的部分**：

| Data ID（导入时用） | 本地备份 | 说明 |
|---------------------|---------|------|
| `ai-service.yaml` | `youyu-ai.yml` | 文件名与 Data ID 不一致 |
| `product-service.yaml` / `order-service.yaml` / `youyu-seckill.yaml` | **无** | 这 3 个服务确实 `import` 了各自的 Data ID，但本目录没有对应备份 |
| — | `youyu-gateway.yml` | **当前是死文件**：`gateway` 的 `application.yml` 里既没有 `spring.cloud.nacos` 也没有 `spring.config.import`，网关路由只由本地 `application.yml` + `application-dev.yml` 提供 |
| — | `common-jwt.yml`、`common-i18n.yml`、`gateway-sentinel.yml`、`gateway-knife4j.yml` | **没有被任何 `spring.config.import` 引用**，靠 Nacos 侧的继承/共享配置或人工放置生效 |

> `youyu-seckill` 是 seckill 服务的 `spring.application.name`（不是 `seckill-service`），
> 所以它的 Data ID 就是 `youyu-seckill.yaml`。

另有一处差异：`youyu-order` 的 import 全部带 `optional:` 前缀，
其余服务不带。带 `optional:` 时 Nacos 拉不到配置不会阻止启动。

## 🔧 Nacos 配置信息

- **Server Address**: `127.0.0.1:8848`（环境变量 `NACOS_SERVER_ADDR`）
- **Namespace**: `youyu-cloud_${spring.profiles.active}`（环境变量 `NACOS_NAMESPACE` 前缀，
  例如本地 dev → `youyu-cloud_dev`）
- **Group**: `DEFAULT_GROUP`（环境变量 `NACOS_GROUP`）
- **File Extension**: `yaml`（`file-extension: yaml`，所以 Data ID 带 `.yaml`）

> 只有 `ai` / `product` / `seckill` / `order` 四个服务的 `application.yml` 里配了
> `spring.cloud.nacos`；`auth` / `user` / `basics` / `gateway` 的 `application.yml`
> 里没有这段配置。本地开发全部走 `application-dev.yml`，不依赖 Nacos。

## 📋 配置优先级

配置加载优先级（从高到低）：

1. `${spring.application.name}.yaml` - 应用专属配置
2. `common-xxl-job.yaml` - 公共 xxl-job 配置（按需导入）
3. `common-sentinel.yaml` - 公共 Sentinel 配置
4. `common-rocketmq.yaml` - 公共 RocketMQ 配置
5. `common-redis.yaml` - 公共 Redis 配置
6. `common-db.yaml` - 公共数据库配置
7. `application-dev.yml` - 开发环境本地配置（本地开发的主要来源）
8. `application.yml` - 基础配置

## 🚀 使用方式

### 在 application.yml 中导入

```yaml
spring:
  config:
    import:
      - "nacos:common-db.yaml"
      - "nacos:common-redis.yaml"
      - "nacos:common-rocketmq.yaml"
      - "nacos:common-sentinel.yaml"
      # 需要跑批 / 定时任务的服务才导入，导入即启用；其他服务不加，保持关闭
      - "optional:nacos:common-xxl-job.yaml"
      - "nacos:${spring.application.name}.yaml"
```

### 通过环境变量覆盖

```bash
# 启动时指定 Nacos 地址
NACOS_SERVER_ADDR=192.168.1.100:8848 \
NACOS_NAMESPACE=prod \
NACOS_GROUP=DEFAULT_GROUP \
java -jar app.jar
```

## 📝 配置说明

- **公共配置**（`common-*.yml`）：所有微服务共享
- **应用专属配置**：各服务自己的 JWT、MQ Group、日志等
- **网关配置**：`youyu-gateway.yml` 存生产路由表（`lb://` 服务发现），
  dev 本地路由在 `youyu-gateway/youyu-gateway-bootstrap/src/main/resources/application-dev.yml`
  （`localhost:900x` 直连）。**这两份必须保持一致**，
  不一致时 `InternalRouteGuard` 会在网关启动时直接拦下

## ⚠️ 注意事项

1. **敏感信息**: 密码等敏感值应通过环境变量或 Nacos 加密功能管理。
   本目录里的 `${DB_HOST:...}`、`${JWT_SECRET:...}` 等占位符即为此设计
2. **配置同步**: 修改 Nacos 配置后，此目录的备份文件应手动同步更新
3. **版本管理**: 建议将重要配置变更提交到版本控制系统
4. **本地开发不需要 Nacos**: 8 个服务 `application.yml` 的
   `spring.profiles.active` 全部是 `dev`，直接用各自的 `application-dev.yml` 即可启动

## 🔄 同步 Nacos 配置

当 Nacos 配置中心的配置发生变更时，请手动更新此目录的对应文件，保持同步。
