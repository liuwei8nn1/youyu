# AI 服务说明

> 📖 **推荐阅读顺序**：本文件（功能概览） → [模块结构](./模块结构.md)（代码组织） → [启动指南](./启动指南.md)（运行项目） → [多模型配置指南](./多模型配置指南.md)（多厂商配置） → [快速参考](./快速参考.md)（API 速查）

## 一、服务概述

YouYu AI Service 是一个独立的 AI 能力微服务，提供文本润色、文本生成等 AI 功能。基于 Spring AI 框架实现，支持多种 AI 提供商（阿里云通义千问、OpenAI、硅基流动等）。

选择独立微服务而非嵌入式的原因：
- 职责清晰，便于统一管理
- 可以集中处理限流、缓存、监控
- 避免每个服务都配置 AI Provider
- 便于后续扩展更多 AI 功能

## 二、模块结构

```
youyu-ai/
├── youyu-ai-api/          # 接口定义层（Feign Client + DTO）
├── youyu-ai-impl/         # 业务实现层（DDD 四层架构）
├── youyu-ai-bootstrap/    # 启动模块（配置 + 入口）
└── youyu-ai-sdk/          # 客户端 SDK（自动配置 + 缓存）
```

详细目录树与分层说明见 [模块结构.md](./模块结构.md)。

## 三、技术栈

- **Spring Boot 4.1.3**
- **Spring AI 2.0.3**（统一 OpenAI 兼容协议；**不使用** spring-ai-alibaba，通义千问走 DashScope compatible-mode）
- **Spring Cloud 2025.1.5 · Spring Cloud Alibaba 2025.1.0.0**
- **Java 25**
- **MyBatis Plus 3.5.18.1**
- **Nacos**（配置中心 + 注册中心）

> 版本矩阵与选型理由见 [技术选型.md](./技术选型.md)。

## 四、支持的 AI 提供商

1. **阿里云通义千问** - 默认
   - 模型：qwen-turbo, qwen-plus, qwen-max
   - 接入方式：`base-url: https://dashscope.aliyuncs.com/compatible-mode/v1`（OpenAI 兼容端点，不依赖 DashScope 专有 SDK）
   - 优势：中文处理能力强，成本低
2. **OpenAI**
   - 模型：gpt-3.5-turbo, gpt-4
   - 优势：国际通用，生态完善
3. **硅基流动（SiliconFlow）** 等 OpenAI 兼容接口

选型建议：中文场景推荐通义千问（成本低、中文处理好）；国际场景推荐 OpenAI；也可按场景混合使用。所有提供商都通过同一个 OpenAI SDK 访问，新增厂商只需在 `youyu.ai.providers` 里改 `base-url`。多提供商配置详见 [多模型配置指南.md](./多模型配置指南.md)。

## 五、核心功能

### 1. 文本润色 `POST /ai/polish`

- 支持多种风格（professional / casual / marketing / concise）
- 支持多语言、长度限制

**请求：**
```http
POST /ai/polish
Content-Type: application/json

{
  "originalText": "这个产品很好用",
  "style": "marketing",
  "targetLanguage": "zh",
  "maxLength": 100
}
```

**响应：**
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "polishedText": "这款产品以其卓越的性能和人性化的设计，为用户带来前所未有的使用体验...",
    "modelName": "dashscope",
    "tokensUsed": 85,
    "processingTimeMs": 1250
  }
}
```

### 2. 文本生成 `POST /ai/generate`

- 支持自定义提示词、主题指定
- 支持长度（short/medium/long）和创造性程度控制

**请求：**
```http
POST /ai/generate
Content-Type: application/json

{
  "prompt": "请为一款智能手表写一段产品介绍",
  "topic": "智能穿戴设备",
  "length": "medium",
  "temperature": 0.7
}
```

**响应：**
```json
{
  "code": 200,
  "message": "success",
  "data": {
    "generatedText": "全新智能手表，融合科技与时尚...",
    "modelName": "dashscope",
    "tokensUsed": 120,
    "processingTimeMs": 1800
  }
}
```

## 六、在其他服务中使用（SDK 集成）

### 1. 添加依赖

```xml
<dependency>
    <groupId>com.youyu</groupId>
    <artifactId>youyu-ai-sdk</artifactId>
</dependency>
```

### 2. 注入客户端并调用

```java
@Service
@RequiredArgsConstructor
public class ProductApplicationService {

    private final AiServiceClient aiServiceClient;

    public String polishProductDescription(String description) {
        AiPolishRequest request = AiPolishRequest.builder()
            .originalText(description)
            .style("marketing")
            .build();

        AiPolishResponse response = aiServiceClient.polishText(request);
        return response.getPolishedText();
    }
}
```

实际业务接入示例见 [商品服务的 AI 集成示例](../商品服务/AI集成示例.md)。

## 七、技术亮点

### 1. 灵活的 AI 提供商切换

通过配置新增/切换提供商（所有厂商统一 OpenAI 兼容协议，只改 `base-url` 与 `model`）：

```yaml
youyu:
  ai:
    providers:
      dashscope:
        api-key: ${DASHSCOPE_API_KEY}
        base-url: https://dashscope.aliyuncs.com/compatible-mode/v1
        model: qwen-plus
```

调用方按 provider key 取 `ChatClient`：`aiTextService.getChatClient("dashscope")`。

### 2. 智能缓存机制

SDK 内置基于 Caffeine 的本地缓存：
- 缓存键包含：原文 + 风格 + 语言 + 长度
- 10 分钟过期，最大 1000 条记录
- 显著降低 API 调用成本

### 3. 完善的降级策略

AI 服务不可用时返回友好错误信息，不影响主业务流程，并记录错误日志便于排查。超时默认 30 秒，支持重试（最多 2 次）。

### 4. DDD 架构实践

- **Interfaces**：Controller 层，处理 HTTP 请求
- **Application**：应用服务层，编排业务流程
- **Domain**：领域服务层，核心业务逻辑
- **Infrastructure**：基础设施层，AI 模型调用与持久化

### 5. 调用统计

- Token 使用量估算、处理耗时统计
- 数据库两张表支撑监控：`yy_ai_call_record`（每次调用明细）、`yy_ai_usage_stats`（按用户和日期聚合）

## 八、注意事项

1. **API Key 安全**：不要将 API Key 硬编码在代码中，使用环境变量、Nacos 配置中心或密钥管理服务
2. **成本控制**：建议设置每日调用上限、单用户调用频率限制、预算告警通知
3. **内容合规**：AI 生成内容建议增加敏感词过滤与人工审核，保留调用日志便于追溯
4. **错误处理**：AI 服务可能因网络或配额问题失败，业务方需做好降级处理

## 九、常见问题

### Q1: 缓存会影响实时性吗？

- 缓存时间为 10 分钟，适合大多数场景
- 需要最新结果的场景可以清除缓存
- 可通过配置调整缓存时间

### Q2: 如何处理 AI 服务超时？

- 已设置合理的超时时间（默认 30 秒）
- 失败时返回友好错误信息
- 可以实现重试机制（最多 2 次）

## 十、后续规划

统一维护在 [AI模块规划](./AI模块规划.md)（任务编号、验收标准、优先级与明确不做的范围都以该文件为准），本文不复述。

## 相关文档

- [启动指南.md](./启动指南.md) - 环境准备与服务启动
- [模块结构.md](./模块结构.md) - 目录树与 DDD 分层说明
- [多模型配置指南.md](./多模型配置指南.md) - 多 AI 提供商配置
- [快速参考.md](./快速参考.md) - 速查卡片
- [Spring AI 官方文档](https://spring.io/projects/spring-ai)
- [阿里云通义千问文档](https://help.aliyun.com/zh/dashscope/)
- [OpenAI API 文档](https://platform.openai.com/docs)