# 监控与 Grafana 大盘

本地用 Docker 起 Prometheus + Grafana，看业务与框架指标。应用侧不需要写代码，指标由 Actuator 暴露，Prometheus 主动拉取。

> 新增或修改指标时先看 [指标埋点规范](../规范/指标埋点规范.md)（类型选型、命名、tag、指标字典）。

![秒杀监控大盘](../assets/screenshots/seckill-dashboard.png)

> 示例：本地跑一次抢购后的面板效果。

## 一、启动

中间件与应用都在容器里（推荐）：

```bash
# 业务栈 + 监控栈一起（同一个 compose 项目、同一个网络）
PROM_CONFIG=prometheus.docker.yml \
docker compose -f docker-compose.yml -f docker-compose.app.yml -f docker-compose.monitoring.yml up -d
```

应用跑在 IDE、只起监控：

```bash
docker compose -f docker-compose.monitoring.yml up -d
```

Windows PowerShell 设置环境变量用 `$env:PROM_CONFIG="prometheus.docker.yml"`。

| 入口 | 地址 | 账号 |
|------|------|------|
| Grafana | http://localhost:3001 | admin / admin |
| Prometheus | http://localhost:9090 | - |
| 大盘 | Grafana → `YouYu` → `YouYu · 全局监控大盘` / `YouYu · 秒杀监控大盘` | - |

端口只绑 `127.0.0.1`。Grafana 用 3001 是因为管理后台已占用 3000。

## 二、两种采集口径

| 文件 | 场景 | 采集目标 |
|------|------|----------|
| `deploy/monitoring/prometheus.local.yml` | 应用在宿主机（IDE 启动） | `host.docker.internal:9000-9010` |
| `deploy/monitoring/prometheus.docker.yml` | 应用在容器里 | `youyu-<服务>:900x` |

容器里的 `localhost` 指向容器自身，抓宿主机必须用 `host.docker.internal`。全容器模式下服务端口没有映射到宿主机，因此必须走容器网络、用服务名。

单次抓取 10s，指标保留 7 天（`--storage.tsdb.retention.time=7d`）。

## 三、指标来源

| 指标 | 来源 | 是否需埋点 |
|------|------|-----------|
| `http_server_requests_seconds_*` | Actuator 自动 | 否 |
| `jvm_*` / `hikaricp_*`（注意不是 `hikari_*`） | Micrometer 自动 | 否 |
| `executor_*` | Spring 默认 `TaskExecutor` 指标（`name` 标签区分执行器） | 否 |
| `thread_pool_*` | 动态线程池自动（按 `pool` 标签区分池子）；**未配置动态池时这些 series 不存在**，看 `executor_*` | 否 |
| `mq_send_duration_seconds_*` / `mq_consume_duration_seconds_*` | 框架 MQ 埋点（发送与消费 Timer 都带同一组固定 SLO 直方图桶） | 是（已埋） |
| `youyu_sentinel_block_total{resource,type}` | 框架 Sentinel 指标扩展（`MetricExtension`，网关与业务服务共用） | 是（已埋） |
| `gateway_inflight_requests` | 网关在途请求 Gauge（`GatewayInFlightFilter`，`doFinally` 减计数） | 是（已埋） |
| `seckill_stock_deduct_total{result}` | 秒杀扣减埋点 | 是（已埋） |
| `seckill_stock_remaining{productId,activityId}` | 秒杀 Gauge，10s 读 Redis | 是（已埋） |
| `seckill_activity_active` | 秒杀 Gauge | 是（已埋） |
| `order_create_total` / `order_pay_total` / `order_timeout_total` | 订单埋点 | 是（已埋） |
| `yy_mq_compensation_pending` / `yy_mq_dead_letter` / `yy_mq_dead_letter_pending` | 框架 MQ 表行数 Gauge，15s 刷新 | 是（已埋） |

指标名注意两点：

- `order.create` 暴露为 `order_create_total`，不要写成 `order_created_*`
- 补偿/死信是 Gauge，名字末尾的 `_total` 会被 Micrometer 去掉，实际是 `yy_mq_dead_letter`

## 四、面板与 PromQL

| 面板 | PromQL |
|------|--------|
| 进行中活动 | `max(seckill_activity_active)` |
| 抢购入口 QPS | `sum(rate(http_server_requests_seconds_count{uri=~"/seckill.*"}[1m]))` |
| 剩余配额合计 | `sum(max by (productId, activityId) (seckill_stock_remaining))` |
| 秒杀下单 P95 | `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{uri=~"/seckill.*"}[5m])))` |
| 扣减结果分布 | `sum by (result) (rate(seckill_stock_deduct_total[1m]))` |
| 订单漏斗 | `sum(rate(order_create_total[1m]))`、`sum(rate(order_pay_total[1m]))` |
| 剩余配额下钻 | `max by (productId, activityId) (seckill_stock_remaining)`（表格：活动 ID / 商品 ID / 剩余配额） |
| MQ 消费 P95 | `histogram_quantile(0.95, sum by (le) (rate(mq_consume_duration_seconds_bucket[5m]))) * 1000` |
| 补偿积压 / 待处理死信 | `sum(max by (application) (yy_mq_compensation_pending))`、`sum(max by (application) (yy_mq_dead_letter_pending))` |
| Sentinel 拦截速率 | `sum by (resource, type) (rate(youyu_sentinel_block_total[1m]))` |
| 网关在途请求 | `sum(gateway_inflight_requests)`（按实例看用 `gateway_inflight_requests{application="gateway-service"}`） |

顶部「服务」变量按 `application` 标签过滤，可只看见某个服务。

## 五、排错

**Target DOWN**

1. Prometheus `/targets` 看错误信息
2. 全容器模式确认服务名和端口：容器内跑的是 `dev` profile，端口 9000-9010，不是 8080
3. IDE 模式确认服务监听在 `0.0.0.0`，且 Windows 防火墙没拦 `host.docker.internal`

**端点返回 500 或 JSON**

说明该服务没暴露 Actuator 端点。依赖 `youyu-starter` 的服务自带默认配置；只依赖 `youyu-framework` 的服务（如网关）需要在 `application.yml` 里自己声明 `management.endpoints.web.exposure.include`。

**MQ 消费 P95 没有数据**

`MqConsumerScanner` 已在注册 Timer 时用 `serviceLevelObjectives` 钉死 7 个 SLO 桶（10/25/50/100/200/500ms/1s，
含 `+Inf` 共 8 个 `le`），应能看到 `mq_consume_duration_seconds_bucket`。若面板无数据：先确认服务是当前版本，
再查 `_bucket` 是否带 `le` 标签；另外 `histogram_quantile` 只能对 `sum by (le)` 后的结果求值，
各服务/实例的桶边界必须一致（都由同一处代码定义）。

注意：不要把 `publishPercentileHistogram()` 加回来——实测它会把 Micrometer 默认的约 68 个指数桶一起导出
（共 76 个 `le`），虽然不影响 P95 正确性，但 series 数量会成倍增加。当前最高有限桶是 1s，
真实 P95 超过 1s 时曲线会贴在 1000ms；需要看更慢的尾部时在 SLO 里补 2s/5s。

**Gateway 没有 route 级指标**

Spring Cloud Gateway 5.0 的前缀是 `spring.cloud.gateway.server.webflux.metrics.enabled`（旧版的 `spring.cloud.gateway.metrics` 已不生效）。
网关 `application.yml` 已经开了这个开关，但实测 `/actuator/prometheus` 里**仍然没有 `spring_cloud_gateway_*`**，
而 `http_server_requests` 的 `uri` 标签在网关侧只有 `UNKNOWN`（路由模板没被识别）。
所以全局大盘的网关流量按 `status` 看（200/401/429），抢购 QPS 沿用网关的 `http_server_requests_seconds_count`。
要恢复 route 级下钻，先确认 SCG 版本对应的开关与 `management.metrics` 过滤，别只改面板 PromQL。

**Sentinel 拦截数**

framework 的 `SentinelMetricsAutoConfiguration` 通过 Sentinel 自带的 `MetricExtension` SPI 注册扩展，
拦截时输出 `youyu_sentinel_block_total{resource,type}`（`type` 归一为 `flow/param_flow/degrade/system/authority`），
网关限流过滤器、网关路由规则、业务接口的流控/熔断/热点/授权共用一个指标，不需要在各拦截点手写 Counter。
若没有该指标：确认服务依赖的是当前 framework（`/actuator/prometheus` 里搜 `youyu_sentinel`），
以及 Sentinel 是否已初始化（`SphU.entry` 被调用时自动回调扩展）。

注意两点：Micrometer 不导出零值 Counter，**没发生过拦截时这条 series 根本不存在**，面板为空不代表接入失败；
启动阶段 CPU 抖动会触发少量 `type="system"` 的拦截，属正常的系统规则保护。

秒杀接口限流、用户频控和活动热点限流均返回 HTTP 429。业务服务抛出 `RateLimitException` 后由 `GlobalExceptionHandler` 统一处理。总量查看 `http_server_requests{status="429"}`。

但**按规则类型细分仍然只能看 `youyu_sentinel_block_total{type}`**：`status="429"` 只告诉你被挡住了，不区分 flow / param_flow / degrade / system，
而且 `authority` 规则返回的是 403 不是 429，在状态码里完全看不到。

**业务错误指标**

`GlobalExceptionHandler` 统一记录两类指标（`ApiErrorMetrics`），**只覆盖 HTTP 状态码表达不了的失败**（目前只有 200 + 业务码的业务拒绝）：

| 指标 | 标签 | 用途 |
|------|------|------|
| `youyu_api_errors_total` | `fault`：`business`；`uri`：控制器模板 | 业务拒绝走 200 + 业务码，只能靠这个看；`uri` 用于下钻到具体接口（参数错误已是真实 400，看 `http_server_requests`） |
| `youyu_api_business_reasons_total` | `key` 为异常携带的 i18n key | 含通用业务码的原因排名，与业务拒绝总数不可相加 |
| `youyu_api_business_errors_total` | `code`：`BusinessFaultException` 的业务码 | `fault="business"` 的下钻（哪个规则失败最多），业务码由代码常量控制，**不要和总量相加** |

401 / 403 / 404 / 405 / 415 / 429 / 5xx 都有真实 HTTP 状态码，一律看 `http_server_requests`，不再单独记一份——否则同一个错误在盘中会有三条曲线。也不要再为它们新增 `type`。

**4xx/5xx 到底看谁**

`http_server_requests` 是**每个服务各记一条**：一次请求经过网关 + 后端服务，会有两条 series。所以：

- **入口错误率 / 入口耗时** → 只取网关：`application="gateway-service"`（一次请求只算一次，是用户视角的真相）；
- **定位是哪个服务出错** → 按 `application` 下钻单服务，**不要 `sum()` 跨服务相加**，否则网关和它的下游会被数两遍；
- 网关自己的故障（404 无路由、503 下游不可达、504 超时）只出现在网关这条上，服务侧没有对应 series。

**token 过期与 401**

过期属于会话生命周期，不是接口错误，因此不进 4xx/5xx：

- access token 过期：网关返回 **HTTP 200 + body code `401002`**，前端静默调用刷新接口并重放原请求；
- refresh token 过期（老用户隔很久回来）：刷新接口返回 **HTTP 200 + body code `401003`**，前端清会话跳登录；
- 员工未改初始密码：网关返回 **HTTP 200 + body code `403003`**，前端跳改密页。它是预期状态，
  若提成 403，每个新员工首次登录后每次业务请求都会把 4xx 打高，所以刻意留在 200。

真正的 401 只剩无效 token、未登录访问受保护接口、验签失败，这些都是需要关注的异常，所以 4xx 面板**不再排除 401**。

`JwtFilter` 另记 `gateway_auth_failures_total{reason}`：`expired` 只作续期基线参考，不进告警；`invalid` 才是告警项。

**网关兜底的状态码**

`GatewayGlobalExceptionHandler` 不再把异常伪装成 200，4xx/5xx 面板里看到的就是真实故障：

| 场景 | HTTP | 说明 |
|------|------|------|
| 无路由 / 路径不存在 | 404 | 扫描器也会产生，`log.warn` 记录，不刷 error |
| 下游实例不可达（连接被拒 / DNS 解析失败） | 503 | 依赖不可用，不是网关自身 bug |
| 下游响应超时 | 504 | 对应告警项 |
| 其他未预期异常 | 500 | `log.error` + 堆栈 |

`Result.code` 与 HTTP 状态一致（不再是固定的 `"500"`），排查时不用对着日志反推。日志**不打印请求头**——里面有 `Authorization` / `Cookie` 原文。

**调整大盘**

`deploy/monitoring/grafana/dashboards/` 下的 `youyu-overview.json`（全局）和 `seckill-overview.json`（专题）
由 provisioning 自动加载，保存后约 10s 生效。也可以在 Grafana UI 里改完导出覆盖对应文件。

## 六、网关 Actuator 的生产暴露

网关不依赖 `youyu-starter`，它的 `management.endpoints.web.exposure.include` 在
`youyu-gateway-bootstrap/src/main/resources/application.yml` 中显式声明为
`health,info,prometheus`，且管理端点与业务共用同一个端口（生产 `8080`，`dev` profile 是 `9006`）。
也就是说，该端口一旦对外可达，`/actuator/prometheus`、`/actuator/health`、`/actuator/info` 就能被公网访问。

- **dev 环境**：可以保留，方便本地直接抓指标；
- **生产环境**：必须由上层 Nginx / K8s Ingress 显式屏蔽 `/actuator/**`（例如 `location ^~ /actuator/ { return 404; }`
  或 Ingress 的 `configuration-snippet`），或者把 Actuator 移到独立管理端口
  （`management.server.port=9090`，只允许 Prometheus / 探针内网访问）。
- 仅修改 `management.endpoints.web.base-path` 只是换路径，不是安全措施。
- 业务服务虽然也暴露 `/actuator/prometheus`，但它们只在集群内网可达，不经过公网入口。

## 七、全局监控大盘

已落地 `youyu-overview.json`（Grafana 标题 `YouYu · 全局监控大盘`），
按“总览 → 网关 → 服务资源 → 业务 → 业务错误 → 告警”六行排布；`seckill-overview.json` 保留为秒杀专题下钻：

| 行 | 面板 |
|----|------|
| 总览 | 抓取目标 UP/总数、入口 QPS、入口 5xx 错误率、入口 P95、网关在途请求 |
| 网关 | 按状态码的 QPS（200/401/429）、4xx/5xx/认证异常、P50/P95/P99、`gateway_inflight_requests`、Sentinel 拦截、access token 过期基线/无效 token |
| 服务资源 | JVM 堆/GC/线程、Hikari 连接池、Redis 命令耗时、MQ 发送/消费 P95、补偿/死信积压、执行器线程/排队/完成速率（`executor_*`）、各服务 4xx/5xx 下钻 |
| 业务 | 秒杀剩余配额/扣减结果/活动数、订单创建/支付/超时漏斗；与秒杀大盘互相跳转，不重复画 |
| 业务拒绝 | `youyu_api_errors_total` 业务拒绝（fault 总量 / application、uri 接口下钻）、`youyu_api_business_errors_total` 业务码 TOP5、拒绝原因和 i18n 缺失 TOP5 |
| 失败排查 | 按服务查看 MQ 发送、消费、延迟投递、死信保存和积压刷新失败。支付失败见订单漏斗。各指标含义见[指标字典](../规范/指标埋点规范.md) |
| 告警 | 5xx 率、P99、MQ 积压、线程池队列、堆内存、Redis/MQ 不可用、网关在途数阈值的建议值（告警在 Grafana Alerting 里配，仓库不维护 Prometheus rules） |

- 变量：`$application`（服务名标签）、`$instance`、`$route`（网关 uri）；顶部链接可跳转到秒杀专题大盘。
- 数据源沿用现有 Prometheus；文件为 `deploy/monitoring/grafana/dashboards/youyu-overview.json`，provisioning 自动加载。
- 全局大盘只放摘要和跳转链接，秒杀大盘保留完整下钻。

> 指标名有三处与最初写法不同，改面板时别再改回去：
> Hikari 是 `hikaricp_connections_*`（不是 `hikari_connections_*`）；线程池用 `executor_*`（`thread_pool_*` 只在配置了动态线程池后才注册）；
> Spring Cloud Gateway 5.0 未暴露 `spring_cloud_gateway_*`，网关侧流量按 `status` 看，`uri` 标签只有 `UNKNOWN`。

## 八、大盘实拍（5 分钟压测）

全栈容器化（7 个后端 + 2 个前端 + Prometheus/Grafana）跑起来后，用混合流量打了 5 分钟：
公开商品/秒杀查询、短链 `/f/**` 高频、无 token 访问受保护接口（401）、同号连续发码（冷却 429）。
时间窗口固定为 `now-5m`，下图即该窗口的真实数据（入口 QPS 114、P95 3 ms、5xx 为 0）。

![全局监控大盘 · 5 分钟窗口](../assets/screenshots/youyu-overview-full.png)

| 网关 4xx/5xx（429 峰值 83 req/s） | 网关请求按状态码 |
|---|---|
| ![网关 4xx/5xx](../assets/screenshots/gateway-errors.png) | ![网关请求按状态码](../assets/screenshots/gateway-status-qps.png) |

| 各服务 4xx/5xx 下钻 | 网关在途与 Sentinel 拦截 |
|---|---|
| ![各服务 4xx/5xx](../assets/screenshots/service-4xx-5xx.png) | ![在途与限流](../assets/screenshots/gateway-inflight-sentinel.png) |

几条读图要点：

- **429 有两个来源**，都进 `http_server_requests{status="429"}`：短链/下载路由的 `RequestRateLimiter`（30/s、burst 60），
  以及 `GlobalIpRateLimitFilter` 的热点参数规则 `global_ip_limit`（每 IP 50/s）。压测把总 QPS 推到 100+ 后，
  大部分请求在网关就被拒，**后端 QPS 反而很低**——这正是限流层该有的形状。
- **“各服务 4xx/5xx（下钻）”只有网关一条线**：请求没穿过网关，product/seckill 自然不会记 4xx。
  要看服务内部错误，得在限流额度内打（本图 200 曲线就是穿过去的那部分）。
- **5xx 恒为 0** 是真实结果，不是没采集：`入口 5xx 错误率` 读的是网关 `outcome="SERVER_ERROR"`。
- **Redis 命令平均耗时为 no data**：dev 未接入 Redisson/Lettuce 命令耗时指标，面板留着占位，
  接入后自动有数据；其余面板均取自实际注册的指标。
- **MQ 发送 P95 为空**：压测只调查询接口，没有消息发送；消费侧曲线来自启动期的消息，真实下单/秒杀后才会有发送数据。
- 秒杀扣减分布需要真实抢购才会出数（压测只读接口），秒杀链路演示看[秒杀专题大盘](#七全局监控大盘)或
  根目录 `README.md` 的界面预览。

## 九、资源占用

| 组件 | 常驻内存 |
|------|----------|
| Prometheus | 约 25 MiB |
| Grafana | 约 75 MiB |

磁盘由 retention 控制，7 天数据几十 MB。不需要 node_exporter / cAdvisor，它们用于看宿主机和容器资源，与业务大盘无关。
