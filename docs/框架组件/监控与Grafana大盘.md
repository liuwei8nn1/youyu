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
| 大盘 | Grafana → `YouYu` → `YouYu · 秒杀监控大盘` | - |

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
| `jvm_*` / `hikari_*` / `lettuce_*` | Micrometer 自动 | 否 |
| `executor_*` | 动态线程池自动 | 否 |
| `mq_send_duration_seconds_*` / `mq_consume_duration_seconds_*` | 框架 MQ 埋点（消费 Timer 带固定 SLO 直方图桶） | 是（已埋） |
| `youyu_sentinel_block_total{resource,type}` | 框架 Sentinel 指标扩展（`MetricExtension`，网关与业务服务共用） | 是（已埋） |
| `seckill_stock_deduct_total{result}` | 秒杀扣减埋点 | 是（已埋） |
| `seckill_stock_remaining{productId,activityId}` | 秒杀 Gauge，10s 读 Redis | 是（已埋） |
| `seckill_activity_active` | 秒杀 Gauge | 是（已埋） |
| `order_create_total` / `order_pay_total` / `order_timeout_total` | 订单埋点 | 是（已埋） |
| `yy_mq_compensation_pending` / `yy_mq_dead_letter` | 框架 MQ 表行数 Gauge，15s 刷新 | 是（已埋） |

指标名注意两点：

- `order.create` 暴露为 `order_create_total`，不要写成 `order_created_*`
- 补偿/死信是 Gauge，名字末尾的 `_total` 会被 Micrometer 去掉，实际是 `yy_mq_dead_letter`

## 四、面板与 PromQL

| 面板 | PromQL |
|------|--------|
| 进行中活动 | `seckill_activity_active` |
| 抢购入口 QPS | `sum(rate(http_server_requests_seconds_count{uri=~"/seckill.*"}[1m]))` |
| 剩余配额合计 | `sum(seckill_stock_remaining)` |
| 秒杀下单 P95 | `histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{uri=~"/seckill.*"}[5m])))` |
| 扣减结果分布 | `sum by (result) (rate(seckill_stock_deduct_total[1m]))` |
| 订单漏斗 | `sum(rate(order_create_total[1m]))`、`sum(rate(order_pay_total[1m]))` |
| 剩余配额下钻 | `seckill_stock_remaining`（表格：活动 ID / 商品 ID / 剩余配额） |
| MQ 消费 P95 | `histogram_quantile(0.95, sum by (le) (rate(mq_consume_duration_seconds_bucket[5m]))) * 1000` |
| 补偿积压 / 死信 | `sum(yy_mq_compensation_pending)`、`sum(yy_mq_dead_letter)` |
| Sentinel 拦截速率 | `sum by (resource, type) (rate(youyu_sentinel_block_total[1m]))` |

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

Spring Cloud Gateway 5.0 的前缀是 `spring.cloud.gateway.server.webflux.metrics.enabled`（旧版的 `spring.cloud.gateway.metrics` 已不生效）。网关 `application.yml` 已开启，重启后会出现 `spring_cloud_gateway_requests_*`；抢购 QPS 目前仍取网关的 `http_server_requests_seconds_count`，两者并存。

**Sentinel 拦截数**

framework 的 `SentinelMetricsAutoConfiguration` 通过 Sentinel 自带的 `MetricExtension` SPI 注册扩展，
拦截时输出 `youyu_sentinel_block_total{resource,type}`（`type` 归一为 `flow/param_flow/degrade/system/authority`），
网关限流过滤器、网关路由规则、业务接口的流控/熔断/热点/授权共用一个指标，不需要在各拦截点手写 Counter。
若没有该指标：确认服务依赖的是当前 framework（`/actuator/prometheus` 里搜 `youyu_sentinel`），
以及 Sentinel 是否已初始化（`SphU.entry` 被调用时自动回调扩展）。

注意两点：Micrometer 不导出零值 Counter，**没发生过拦截时这条 series 根本不存在**，面板为空不代表接入失败；
启动阶段 CPU 抖动会触发少量 `type="system"` 的拦截，属正常的系统规则保护。

注意：网关限流返回的是 **HTTP 200 + body `code=429`**（`WebUtil.writeTooManyRequests` 显式设了 `HttpStatus.OK`），服务端 `@SentinelResource` 的 blockHandler 也一样，所以**不能靠 `status="429"` 统计**，只能看上表这个 Counter。

**调整大盘**

`deploy/monitoring/grafana/dashboards/seckill-overview.json` 由 provisioning 自动加载，保存后约 10s 生效。也可以在 Grafana UI 里改完导出覆盖该文件。

## 六、资源占用

| 组件 | 常驻内存 |
|------|----------|
| Prometheus | 约 25 MiB |
| Grafana | 约 75 MiB |

磁盘由 retention 控制，7 天数据几十 MB。不需要 node_exporter / cAdvisor，它们用于看宿主机和容器资源，与业务大盘无关。
