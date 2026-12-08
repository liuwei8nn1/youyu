# ADR 0002 — 为什么选 RocketMQ 做消息队列

- 状态：已采纳
- 日期：2026-12-08
- 关联：docs/框架组件/MQ组件技术实现.md、docs/框架组件/MQ消息补偿.md

## 背景

订单超时自动关单（延时消息）、秒杀下单削峰（异步落单）、库存回滚等场景需要 MQ。个人项目，希望 dev 环境不依赖额外中间件也能跑通全链路。

## 决策

生产后端用 RocketMQ（`rocketmq-spring-boot-starter`）；框架层做 Adapter 抽象，`youyu.mq.backend` 可切换 `rocketmq` / `redis_stream` / `log_only`，dev 默认走 `redis_stream`（本地 Redis Stream 全链路，零 Broker 依赖）。

## 理由

1. **原生延时消息**：订单超时关单是刚需，RocketMQ 原生支持（项目内经 `MqDelayLevelConverter` / ZSet 统一封装）；Kafka 没有原生延时。
2. **tag 过滤 + 顺序/重试语义完整**：业务按 topic + tag 细分消息，消费重试、死信语义开箱即用。
3. **生态一致**：与 Nacos、Sentinel 同属 Spring Cloud Alibaba，版本统一管理。
4. **dev 不受 Broker 绑架**：Adapter 按 `@ConditionalOnProperty(youyu.mq.backend)` 装配，dev 用 redis_stream 后端跑同一套业务代码（Producer/Consumer 零改动），CI 和本地无需装 RocketMQ；`log_only` 后端还能做纯日志零网络验证。
5. **发送失败有兜底**：`YouYuMqTemplate` 发送失败自动落补偿表，重试/死信/幂等由框架统一提供，业务不自己造。

## 备选方案与放弃原因

| 方案 | 放弃原因 |
|------|----------|
| Kafka | 无原生延时消息（要自建延时服务）；吞吐优势对本项目场景无意义 |
| RabbitMQ | 延时依赖插件（delayed-message-exchange），与 Spring Cloud Alibaba 生态不同源 |
| Redis Stream 直接当生产 MQ | 作为 dev 后端合适，但缺原生事务消息与成熟运维工具，不适合作为唯一生产后端 |

## 后果

- dev yml 保留 `RocketMQAutoConfiguration` 排除（不连 Broker），prod 配置经 Nacos 的 `common-rocketmq.yaml` 下发。
- 业务代码只面向 `YouYuMqTemplate` 与 `@MqHandler`，不允许直接依赖 RocketMQ 原生 API（Adapter 才碰）。
- topic / tag / delay 三个概念独立传递，禁止拼接 destination（见 MQ组件技术实现「路由三概念分离」）。
