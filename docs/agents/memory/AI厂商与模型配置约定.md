# AI 厂商与模型配置约定

> 权威文档：[`docs/服务文档/AI服务/AI服务说明.md`](../../服务文档/AI服务/AI服务说明.md)（字段表与接口在那边，这里只记改造后的结构取舍与排查要点）

## 父子表与字段

- 模型表 `yy_ai_model_config` 用 **`provider_id`** 关联 `yy_ai_provider_config.id`，不再有 `provider_code` 列（唯一键 `(provider_id, model_code, delete_time)`，索引 `idx_provider_enabled_sort`）。`provider_code` 由仓储加载时批量回填到领域模型，不落库。
- 两表都有 `sort_order`（展示排序，升序）与 `weight`（自动路由权重 0–100）；**`weight=0` 表示不参与自动路由**（语义已定，当前自动路由尚未实现，权重只存不用）。
- `max_model_calls_per_run` 在模型配置表，默认 **10**。
- `vendor` 创建后不可改；删除厂商时有子模型直接报 `AI_PROVIDER_HAS_MODELS`。
- 新增厂商支持快捷加模型（`presetModels` 批量建），也可后续单独加。

## 厂商枚举与参数

- 厂商标识是枚举 [`AiVendor`](../../../youyu-ai/youyu-ai-api/src/main/java/com/youyu/ai/api/constant/AiVendor.java)：`DASHSCOPE` / `DEEPSEEK` / `SILICONFLOW` / `OPENAI` / `CUSTOM`；声明展示名、默认 baseUrl、默认思考字段与思考口径；未知值回落 `CUSTOM`。
- `vendor_params` 落库是 `VARCHAR(2048)` 的 JSON 字符串（**不是 JSONB**），Java 侧用 String 自己序列化，解析统一到**单一大全类** [`VendorParams`](../../../youyu-ai/youyu-ai-api/src/main/java/com/youyu/ai/api/constant/vendor/VendorParams.java)：`reasoningKey` / `reasoningMode` / `streamUsage` / `enableThinking` / `topK` / `extra`，字段注释标注适用厂商。
- 已删除按厂商拆的 `OpenAiCompatParams` / `DashScopeParams` 与 `AiVendor.paramsType`；新增厂商差异项优先复用已有 key，确需新增再往 `VendorParams` 加字段并**同步在 `VendorParamsResolver.merge` 里补一行**（否则模型级配置对该字段不生效，这是之前漏 `enableThinking` / `topK` 的原因）。
- 反序列化忽略未声明字段（未知 key 直接丢弃，不报错）；字段类型不匹配仍视为非法，保存时报 `AI_VENDOR_PARAMS_INVALID`。
- 运行时 `VendorParamsResolver` 先取厂商级、模型级非空字段覆盖，产出 `reasoningKey` / `reasoningMode` 写进 `ModelRequest` 上下文；`ReasoningContentExtractor` 按声明字段取（message metadata → response metadata），取不到才回落通用扫描；`AiTurnRecorder` 按 `reasoningMode` 消费思考增量（`CUMULATIVE` 取新增后缀 / `DELTA` 直接追加，空或非法值回落前缀启发式）。
- 当前未接线：`enableThinking` / `topK` / `extra` 与模型级 `streamUsage` 仅存储/合并，尚未进入实际模型请求，见待办清单。
- `streamUsage` 决定是否请求 `stream_options.include_usage`（默认 `true`）。
- 所有厂商统一走 OpenAI Chat Completions 协议，差异只在参数与字段；`api_type` 不建列。

## 排查要点

- 模型按 `provider_id` 解析：`ModelCatalog.findEnabledChatByProviderIdAndModel(Long, String)`，列表按 `sort_order ASC → weight DESC → providerCode → modelCode` 排序；`resolveTarget` 用 `providerCatalog.requireById(...)`。
- `scene_route` 仍按 `provider_code` 字符串引用，本轮未动（可能废弃）。
- 存量知识库文档 `embedding_model` 仍是 `providerCode:modelCode` 格式（`ModelCatalog.embeddingModelKey()` 保持该格式），别改成 providerId，否则要重嵌入。
