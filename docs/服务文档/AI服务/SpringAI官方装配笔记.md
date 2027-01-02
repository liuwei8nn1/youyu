# Spring AI 官方多提供商装配笔记

> 记录 Spring AI **2.0.3** 官方自动装配在「多 provider」场景下的语义：bean 怎么注册、同类型能不能多个、`spring.ai.model.chat` 到底管什么。
> 本文只写官方行为，不写本项目的封装。结论来自 2.0.3 jar 的 `javap` 核对，不是凭文档印象。

## 一、装配机制

1. 一个 provider 一个 starter：`spring-ai-starter-model-openai` / `-anthropic` / `-ollama` / `-mistral-ai` / `-deepseek` / `-google-genai` / `-bedrock` …（2.0.3 BOM 里的模型 starter 清单）。
2. starter 在 classpath 上，就按 `spring.ai.<provider>.*` 自动建一个 `ChatModel` bean，bean 名取方法名，例如 openai 的是 `openAiChatModel`。
3. `spring.ai.model.chat` 决定「哪一家」的 chat 自动装配生效。源码写的是：

```java
@ConditionalOnProperty(name = "spring.ai.model.chat", havingValue = "openai", matchIfMissing = true)
```

`matchIfMissing = true` 是关键：**不写这个键时 openai 的装配默认也生效**。所以同时引了多个 provider starter、又没显式指定时，每家都满足条件，最终靠 `@ConditionalOnMissingBean` 和自动装配顺序决出胜负——能跑，但不可控。多 starter 场景必须显式写；写 `none` 表示全部关闭。

4. 官方只自动注册**一个** `ChatClient.Builder`（`spring-ai-autoconfigure-model-chat-client`），形参是单个 `ChatModel`；`ChatClient` 本身没有自动 bean，要自己 `build()` 或自己声明 `@Bean`。

## 二、同类型能不能配多个 bean

能，但不是官方白送，分三种情况：

| 类型 | 官方行为 | 想多个怎么办 |
|---|---|---|
| `ChatModel` | 一个 provider 一个 bean（`OpenAiChatModel`、`OllamaChatModel`…），类型不同但都实现 `ChatModel` 接口 | 多个同时在容器里，`ChatClient.Builder` 注入会因不唯一而失败；要么用 `spring.ai.model.chat` 只留一个，要么给要用的标 `@Primary` |
| `ChatClient` | 不按 provider 批量注册 | 自己声明多个 `@Bean("openaiClient")` / `@Bean("zhipuClient")`，注入时 `@Qualifier`；裸 `@Autowired ChatClient` 必撞 `NoUniqueBeanDefinitionException` |
| `ChatClient.Builder` | 只有 `chatClientBuilder` 一个 | 不会按 provider 分多份，别指望 |

自定义多个 `ChatClient` 的写法：

```java
@Bean("openaiClient")
ChatClient openaiClient(OpenAiChatModel model) {
    return ChatClient.builder(model).build();
}

@Bean("zhipuClient")
ChatClient zhipuClient(OpenAiChatModel model) {   // 智谱走 OpenAI 兼容端点
    return ChatClient.builder(model).build();
}
```

## 三、官方单 provider 配置示例

属性前缀已核对：`spring.ai.openai`（`OpenAiCommonProperties`）、`spring.ai.openai.chat`（`OpenAiChatProperties`）。

```yaml
spring:
  ai:
    model:
      chat: openai            # 多 starter 并存时必写；none = 全部关闭
    openai:
      api-key: ${OPENAI_API_KEY}
      base-url: https://api.openai.com/v1
      chat:
        options:
          model: gpt-4o-mini
          temperature: 0.7
```

换厂商就换前缀和 model，并把 `spring.ai.model.chat` 改成对应值，例如 `spring.ai.deepseek.*`、`spring.ai.ollama.*`。

2.0.3 里没有官方 starter 的厂商（智谱、Moonshot 的 autoconfigure 只到 1.0.0），只能走 OpenAI 兼容端点：仍然写 `spring.ai.openai.*`，把 `base-url` 指到对方的兼容地址。

## 四、本项目的选择

不用这套：`youyu-ai-bootstrap/application.yml` 里 `spring.ai.model.*` 全为 `none`，官方装配整体关闭；`ChatClient` 由 `AiChatClientRegistry`（`infrastructure/external/adapter/chat`）按 `ProviderCatalog` 的快照统一构建，DB 为 `yy_ai_provider_config`。省掉的正是这套自动装配与「key 必须在 yml」的耦合，设计原因见 [技术选型](./技术选型.md) 第六节与 [AI模块规划](./AI模块规划.md) 3.1 节（模型、密钥与配置）。
