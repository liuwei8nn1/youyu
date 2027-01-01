# AI 厂商与模型配置约定

> 权威文档：[`docs/服务文档/AI服务/AI服务说明.md`](../../服务文档/AI服务/AI服务说明.md)（字段表与接口在那边，这里只记改造后的结构取舍与排查要点）

## 核心原则：无默认厂商、无默认模型

- `yy_ai_provider_config` 只保存接入信息与密钥：`provider_code / display_name / base_url / vendor / vendor_params / sort_order / api_key_cipher / enabled / timeout_ms / max_retries / health_status / last_check_time / config_version / remark`。**不再保存 `model`、`is_default`、`weight`、`input_price_per_1k`、`output_price_per_1k`**。
- `yy_ai_model_config` 保存具体模型及单价/策略：`model_type / provider_id / model_code / display_name / enabled / sort_order / weight / input_price_per_1k / output_price_per_1k / vendor_params / 上下文与摘要参数 / embedding_dimension`。一个 provider 可配置多个模型；`provider_code` 由仓储加载时批量回填，不落库。唯一键 `(provider_id, model_code, delete_time)`，索引 `idx_model_provider_enabled_sort (provider_id, enabled, sort_order)`。
- `yy_ai_scene_route` 按模型 ID 引用：`model_id BIGINT NOT NULL`（2026-12-26 已删除 `fallback_model_id`，降级整套移除）；保存时模型必须是存在且非 EMBEDDING 的 CHAT 模型；删除模型时被路由引用则拦截。
- 单价随模型走：CHAT 区分输入/输出单价；EMBEDDING 用 `input_price_per_1k` 作为向量单价，`output_price_per_1k` 恒为 0。
- `weight`（0–100）参与自动选路排序：`sort_order ASC → weight DESC → providerCode → modelCode`。
- `max_model_calls_per_run` 在模型配置表，默认 **10**。
- `vendor` 创建后不可改；删除厂商时仍有子模型直接报 `AI_PROVIDER_HAS_MODELS`。
- 新增厂商支持快捷加模型（`presetModels` 批量建，单价取预置值，当前不强制预置列表校验），也可后续单独加。

## 模型选择规则（`ModelSelectionService`）

1. 显式指定 `modelId`：必须是启用 CHAT 模型且所属 provider 可用；失败直接报错，不切换到其他模型（用户可在 H5 换模型后重试）。
2. 自动模式（`resolveScene`）：场景路由自身 → `DEFAULT` 路由；路由模型启用且 provider 可用则使用路由的 `model_id`（当前最简单的 select + 排序策略）。
3. 路由未命中或路由模型不可用：`ModelCatalog.listEnabledChat()` 按 `sort_order ASC → weight DESC → providerCode → modelCode` 排序后取第一个可用 CHAT 模型，其 provider 不可用时继续尝试下一个。
4. 没有任何可用模型：报 `AI_MODEL_NOT_CONFIGURED`。
5. 单轮失败不降级：H5 用 `retryTurnId` 重试同一轮，每次请求重新解析目标（自动模式重算路由、手选模型用当前所选 `modelId`），每轮最多 5 次；仅会话最后一轮、首段输出前失败（`FAIL` 且非 `SAVE_FAILED`）可重试，吐字后 `PARTIAL` 与回答落库失败均不可重试；重试开始时轮次切 `RUNNING` 并更新 `trace_id`。

`ProviderCatalog` 已移除“唯一默认 / 多默认报错”逻辑，仅按 `provider_code` 或主键解析启用且配了 key 的提供商。

## 厂商枚举与参数

- 厂商标识是枚举 [`AiVendor`](../../../youyu-ai/youyu-ai-api/src/main/java/com/youyu/ai/api/constant/AiVendor.java)：`DASHSCOPE` / `DEEPSEEK` / `SILICONFLOW` / `OPENAI` / `CUSTOM`；声明展示名、默认 baseUrl、默认思考字段与思考口径；未知值回落 `CUSTOM`。
- `vendor_params` 落库是 `VARCHAR(2048)` 的 JSON 字符串（**不是 JSONB**），Java 侧用 String 自己序列化，解析统一到**单一大全类** [`VendorParams`](../../../youyu-ai/youyu-ai-api/src/main/java/com/youyu/ai/api/constant/vendor/VendorParams.java)：`reasoningKey` / `reasoningMode` / `streamUsage` / `enableThinking` / `topK` / `extra`。
- 反序列化忽略未声明字段（未知 key 直接丢弃，不报错）；字段类型不匹配仍视为非法，保存时报 `AI_VENDOR_PARAMS_INVALID`。
- 管理端用复用的结构化弹窗 `VendorParamsEditor` 编辑厂商级与模型级参数，不再裸编辑 `{}` JSON；布尔项提供“继承 / 开启 / 关闭”三态。模型级只保存覆盖项，运行时再合并，不把厂商参数复制进模型行。
- 摘要压缩默认阈值不再固定 1000：按 `min(max(1024, contextWindowTokens / 2), contextWindowTokens - 1)` 推导（32k → 16000，1024 → 1023，始终小于窗口）；管理端上下文窗口与阈值联动用同一公式（用户未手动改阈值时自动跟随）。
- 运行时 `VendorParamsResolver` 先取厂商级、模型级非空字段覆盖，产出 `reasoningKey` / `reasoningMode` 写进 `ModelRequest` 上下文；`ReasoningContentExtractor` 按声明字段取（message metadata → response metadata），取不到才回落通用扫描；`AiTurnRecorder` 按 `reasoningMode` 消费思考增量（`CUMULATIVE` 取新增后缀 / `DELTA` 直接追加，空或非法值回落前缀启发式）。
- 当前未接线：`enableThinking` / `topK` / `extra` 与模型级 `streamUsage` 仅存储/合并，尚未进入实际模型请求，见待办清单。
- `streamUsage` 决定是否请求 `stream_options.include_usage`（默认 `true`）。
- 所有厂商统一走 OpenAI Chat Completions 协议，差异只在参数与字段；`api_type` 不建列。

## 排查要点

- 模型按主键解析：`ModelSelectionService.requireEnabledChat(modelId)` / `findEnabledChat(modelId)` → `ModelCatalog.findEnabledChat(id)` + `ProviderCatalog.requireById(providerId)`。
- 场景路由只有 `modelId`；未配置路由或路由模型不可用时不再回落到“默认提供商”，而是按排序取第一个可用 CHAT 模型（`resolveScene`）。
- `AiChatClientRegistry` 构建 `ChatModel` 时不再固定 `.model(...)`，每次请求通过 `ChatOptions.model(target.model())` 指定模型；连通性测试 `ping(config, modelCode)`。
- 存量知识库文档 `embedding_model` 仍是 `providerCode:modelCode` 格式（`ModelCatalog.embeddingModelKey()` 保持该格式），别改成 providerId，否则要重嵌入。