---
name: new-service
description: 生成符合项目分层规范的新服务脚手架（api/impl/sdk/bootstrap 四模块、启动类、dev/prod 配置、示例 internal Feign 契约、SQL 占位），并输出网关路由、Nacos、SQL、菜单权限、文档登记等手工收尾清单。新增业务服务时用。
---

# new-service

生成一个可直接编译通过的新服务骨架，规则来自 [新增模块检查清单](../../../规范/新增模块检查清单.md)。
**骨架只搭结构，业务代码一个不写**——生成的示例 internal 接口用于演示契约写法，接入真实业务时替换。

## 何时触发

- 需要新增一个业务服务（`youyu-xxx`）
- 迁移/拆分出一个新域

## 怎么跑

```bash
node docs/agents/skills/new-service/scripts/scaffold.mjs --name inventory --port 9008 --desc "库存服务"
```

- `--name`：服务名，kebab-case（生成 `youyu-{name}` 四模块、包 `com.youyu.{name}`、服务名 `{name}-service`）
- `--port`：dev 端口（先看网关路由注释里已占用的端口，避开）
- `--desc`：中文服务描述（写进 pom description 与 SQL 头注释）
- 目标目录已存在时拒绝执行；根 pom **不会自动改**，收尾清单里会提醒

## 生成什么

| 路径 | 内容 |
|------|------|
| `youyu-{name}/pom.xml` | 聚合父 pom（api / impl / sdk / bootstrap 四模块） |
| `youyu-{name}-api` | 只依赖 youyu-common + openfeign；示例 `InternalFeignClient` 契约（`POST /internal/{name}/ping`） |
| `youyu-{name}-impl` | starter/web/mybatis-plus/mysql/mapstruct/lombok/auth-api（@Permission 用）；therapi 处理器块；示例 internal Controller；i18n messages 空文件 |
| `youyu-{name}-sdk` | 空壳（仅依赖 api），需要对外暴露客户端能力时再填 |
| `youyu-{name}-bootstrap` | 启动类（BaseApplication + MapperScan）+ application.yml / dev / prod 全套 + sentinel 目录 |
| `sql/init-{name}.sql` | 占位头注释（建表后跑 db-init-check 校验） |

## 手工收尾（脚本跑完会再打印一遍）

1. **根 pom** 注册 `<module>youyu-{name}</module>`
2. **网关路由**：`youyu-gateway-bootstrap/src/main/resources/application-dev.yml`（以及 Nacos 的 gateway-service.yaml）加路由——`Path=/api/{name}/**` + `- NotInternal=` + PermissionFilter + `StripPrefix=2`
3. **Nacos**：`nacos-config/` 加 `{name}-service.yaml`（prod 数据源等，参考现有服务）
4. **建表**：`sql/init-{name}.sql` 按 [数据库设计规范](../../../规范/数据库设计规范.md) 写，跑 `node docs/agents/skills/db-init-check/scripts/check.mjs`
5. **权限码**：新增权限码同步进菜单数据（init-auth.sql 或迁移脚本）
6. **文档**：`docs/README.md` 登记；服务文档放 `docs/服务文档/`
7. **全量编译**：根目录 `mvn clean install -DskipTests`
8. **逐项过** [新增模块检查清单](../../../规范/新增模块检查清单.md)

## 边界

- 不自动注册根 pom module、不改网关与 Nacos 配置——涉及共享文件，由人确认后再改
- MQ（RocketMQ / Redis Stream）、xxl-job 不在骨架里：dev 默认排除 RocketMQ 自动配置，需要时按 order 服务接
- 带 merchant_id 的表要接 `MerchantScopedRepositoryImpl`，骨架不含业务表所以未预置
