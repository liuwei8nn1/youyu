# ADR 0001 — 为什么选 Nacos 做注册中心与配置中心

- 状态：已采纳
- 日期：2026-12-08
- 关联：Spring Cloud Alibaba 2025.1.0.0

## 背景

微服务需要两件基础设施：服务注册发现（服务间 Feign 调用要找得到对方）与配置中心（环境配置集中管理、支持热更）。本项目是个人学习型脚手架，运维资源有限，希望基础设施尽量少而合一。

## 决策

统一使用 Nacos 同时承担注册中心与配置中心，通过 Spring Cloud Alibaba 接入。

## 理由

1. **一套组件两个职责**：注册 + 配置合一，本地只需要起一个 Nacos，运维面最小。
2. **生态一致**：与 Sentinel、RocketMQ 同属 Spring Cloud Alibaba 体系，依赖版本由同一个 BOM 管理，无需额外适配。
3. **配置热更是框架能力的地基**：动态线程池（Nacos 变更回调调 core/max）、Sentinel 规则推送、`youyu.*` 开关项都依赖 Nacos 的 `@RefreshScope` / 变更监听，换别的配置中心这些组件要重写。
4. **按环境隔离**：namespace 采用 `youyu-cloud_{profile}`（dev/prod 各一份），dev 环境可整体禁用（各服务 dev yml 里 `enabled: false`），本地开发零 Nacos 也能跑。

## 备选方案与放弃原因

| 方案 | 放弃原因 |
|------|----------|
| Eureka | 仅注册中心，配置还要另起一套；社区进入维护模式 |
| Consul + Spring Cloud Config | 两个组件、KV 与配置语义混用，运维面更大 |
| ZooKeeper | CAP 取向偏 CP，运维复杂，API 不友好 |
| K8s Service + ConfigMap | 尚未容器化上 K8s，且配置热更能力弱于 Nacos |

## 后果

- 各服务 prod yml 通过 `nacos:` import 聚合公共配置（common-db / common-redis / common-rocketmq / common-sentinel / common-xxl-job）+ 服务私有配置。
- 敏感配置用 `yy-encr:` 密文存放（见 docs/框架组件/配置中心加密.md）。
- 依赖 Nacos 的组件（动态线程池、Sentinel 推送）在 dev 关闭 Nacos 时需走本地默认值兜底，开发时注意。
