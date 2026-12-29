package com.youyu.ai.api.constant;

import com.youyu.common.constant.BaseI18nKey;

/**
 * AI 国际化键值常量。
 * <p>
 * 放在 api 模块：api 模块的入参 Form（{@code AiGenerateRequest} / {@code AiPolishRequest}）
 * 在 {@code validate()} 里要用，impl 侧同样引用这一份，避免两处各写一套 key。
 * <p>
 * 新增 key 时 {@code messages.properties}（英文）与 {@code messages_zh_CN.properties}（中文）都要补。
 */
public class AiI18nKey extends BaseI18nKey {

    /** 尚未配置任何可用提供商 */
    public static final String AI_NOT_CONFIGURED = "ai.not.configured";

    /** 指定的提供商不可用或已停用: {0} */
    public static final String AI_PROVIDER_NOT_AVAILABLE = "ai.provider.not.available";

    /** 启用多个提供商但未指定默认 */
    public static final String AI_DEFAULT_PROVIDER_AMBIGUOUS = "ai.default.provider.ambiguous";

    /** 生成提示词不能为空 */
    public static final String AI_PROMPT_REQUIRED = "ai.prompt.required";

    /** 生成提示词超过长度上限: {0} */
    public static final String AI_PROMPT_TOO_LONG = "ai.prompt.too.long";

    /** 生成长度取值非法 */
    public static final String AI_LENGTH_INVALID = "ai.length.invalid";

    /** 生成主题超过长度上限: {0} */
    public static final String AI_TOPIC_TOO_LONG = "ai.topic.too.long";

    /** 创造性程度超出 0-1 */
    public static final String AI_TEMPERATURE_INVALID = "ai.temperature.invalid";

    /** 最大 Token 数超出允许区间: {0}-{1} */
    public static final String AI_MAX_TOKENS_INVALID = "ai.max.tokens.invalid";

    /** 待润色文本不能为空 */
    public static final String AI_ORIGINAL_TEXT_REQUIRED = "ai.original.text.required";

    /** 待润色文本超过长度上限: {0} */
    public static final String AI_ORIGINAL_TEXT_TOO_LONG = "ai.original.text.too.long";

    /** 润色方向说明超过长度上限: {0} */
    public static final String AI_HINT_TOO_LONG = "ai.hint.too.long";

    /** 润色风格取值非法 */
    public static final String AI_STYLE_INVALID = "ai.style.invalid";

    /** 最大长度限制超出允许区间: {0}-{1} */
    public static final String AI_MAX_LENGTH_INVALID = "ai.max.length.invalid";

    /** 目标语言超过长度上限: {0} */
    public static final String AI_TARGET_LANGUAGE_TOO_LONG = "ai.target.language.too.long";

    /** 通用字段长度超限: {0} */
    public static final String AI_FIELD_TOO_LONG = "ai.field.too.long";

    /** 厂商标识取值非法: {0} */
    public static final String AI_VENDOR_INVALID = "ai.vendor.invalid";

    /** 厂商参数 JSON 不合法或含未识别字段 */
    public static final String AI_VENDOR_PARAMS_INVALID = "ai.vendor.params.invalid";

    /** 排序值必须在 {0} 到 {1} 之间 */
    public static final String AI_SORT_ORDER_INVALID = "ai.sort.order.invalid";

    /** 权重必须在 {0} 到 {1} 之间 */
    public static final String AI_WEIGHT_INVALID = "ai.weight.invalid";

    /** 默认提供商必须处于启用状态 */
    public static final String AI_PROVIDER_DEFAULT_MUST_ENABLED = "ai.provider.default.must.enabled";

    /** 默认提供商不能直接停用或取消默认，请先切换默认 */
    public static final String AI_PROVIDER_DEFAULT_CANNOT_DISABLE = "ai.provider.default.cannot.disable";

    // ==================== 管理端：提供商配置 ====================

    /** 提供商不存在 */
    public static final String AI_PROVIDER_NOT_FOUND = "ai.provider.not.found";

    /** 提供商编码不能为空 */
    public static final String AI_PROVIDER_CODE_REQUIRED = "ai.provider.code.required";

    /** 提供商编码格式非法 */
    public static final String AI_PROVIDER_CODE_INVALID = "ai.provider.code.invalid";

    /** 提供商编码已存在: {0} */
    public static final String AI_PROVIDER_CODE_EXISTS = "ai.provider.code.exists";

    /** 展示名不能为空 */
    public static final String AI_PROVIDER_NAME_REQUIRED = "ai.provider.name.required";

    /** 接口地址不能为空 */
    public static final String AI_PROVIDER_BASE_URL_REQUIRED = "ai.provider.base.url.required";

    /** 接口地址格式非法 */
    public static final String AI_PROVIDER_BASE_URL_INVALID = "ai.provider.base.url.invalid";

    /** 模型名称不能为空 */
    public static final String AI_PROVIDER_MODEL_REQUIRED = "ai.provider.model.required";

    /** API Key 不能为空 */
    public static final String AI_PROVIDER_API_KEY_REQUIRED = "ai.provider.api.key.required";

    /** 超时时间超出允许区间: {0}-{1} */
    public static final String AI_PROVIDER_TIMEOUT_INVALID = "ai.provider.timeout.invalid";

    /** 重试次数超出允许区间: {0}-{1} */
    public static final String AI_PROVIDER_RETRIES_INVALID = "ai.provider.retries.invalid";

    /** 单价不能为负数 */
    public static final String AI_PROVIDER_PRICE_INVALID = "ai.provider.price.invalid";

    /** 提供商仍被场景路由引用: {0} */
    public static final String AI_PROVIDER_IN_USE = "ai.provider.in.use";

    /** 连通性测试失败 */
    public static final String AI_PROVIDER_TEST_FAILED = "ai.provider.test.failed";

    // ==================== 管理端：模型配置 ====================

    /** 模型配置不存在 */
    public static final String AI_MODEL_NOT_FOUND = "ai.model.not.found";

    /** 提供商编码不能为空 */
    public static final String AI_MODEL_PROVIDER_REQUIRED = "ai.model.provider.required";

    /** 所属提供商不存在: {0} */
    public static final String AI_MODEL_PROVIDER_NOT_FOUND = "ai.model.provider.not.found";

    /** 模型编码不能为空 */
    public static final String AI_MODEL_CODE_REQUIRED = "ai.model.code.required";

    /** 模型已配置: {0} */
    public static final String AI_MODEL_EXISTS = "ai.model.exists";

    /** 展示名不能为空 */
    public static final String AI_MODEL_NAME_REQUIRED = "ai.model.name.required";

    /** 上下文窗口超出允许区间: {0}-{1} */
    public static final String AI_MODEL_CONTEXT_WINDOW_INVALID = "ai.model.context.window.invalid";

    /** 请求窗口条数超出允许区间: {0}-{1} */
    public static final String AI_MODEL_CONTEXT_MESSAGES_INVALID = "ai.model.context.messages.invalid";
    /** 模型配置：单次用户提问内最多模型迭代次数不合法 */
    public static final String AI_MODEL_MAX_MODEL_CALLS_INVALID = "ai.model.max.model.calls.invalid";

    /** 摘要触发 token 超出允许区间: {0}-{1} */
    public static final String AI_MODEL_SUMMARY_TRIGGER_INVALID = "ai.model.summary.trigger.invalid";

    /** 摘要保留条数超出允许区间: {0}-{1} */
    public static final String AI_MODEL_SUMMARY_KEEP_INVALID = "ai.model.summary.keep.invalid";

    /** 字符/token 比值超出允许区间: {0}-{1} */
    public static final String AI_MODEL_CHARS_PER_TOKEN_INVALID = "ai.model.chars.per.token.invalid";

    /** 模型不存在或已停用 */
    public static final String AI_MODEL_NOT_AVAILABLE = "ai.model.not.available";
    /** 尚未配置可用的 AI 聊天模型 */
    public static final String AI_MODEL_NOT_CONFIGURED = "ai.model.not.configured";
    /** 模型被场景路由引用，不能删除 */
    public static final String AI_MODEL_IN_USE = "ai.model.in.use";

    /** 摘要触发阈值({0})必须小于上下文窗口({1}) */
    public static final String AI_MODEL_TRIGGER_EXCEEDS_WINDOW = "ai.model.trigger.exceeds.window";

    /** 提供商下仍配置有模型，不能删除 */
    public static final String AI_PROVIDER_HAS_MODELS = "ai.provider.has.models";

    /** 模型类型取值非法 */
    public static final String AI_MODEL_TYPE_INVALID = "ai.model.type.invalid";

    /** 向量维度仅支持固定值: {0} */
    public static final String AI_MODEL_EMBEDDING_DIMENSION_INVALID = "ai.model.embedding.dimension.invalid";

    /** 向量单价超出允许区间: 0-{0} */
    public static final String AI_MODEL_EMBEDDING_PRICE_INVALID = "ai.model.embedding.price.invalid";
    /** 模型单价区间非法 */
    public static final String AI_MODEL_PRICE_INVALID = "ai.model.price.invalid";

    /** 全局只能启用一个 Embedding 模型 */
    public static final String AI_EMBEDDING_MULTIPLE_ENABLED = "ai.embedding.multiple.enabled";

    /** Embedding 模型配置正在被修改，请稍后再试 */
    public static final String AI_EMBEDDING_LOCK_BUSY = "ai.embedding.lock.busy";

    // ==================== 管理端：知识库 ====================

    /** 资料不存在或已删除 */
    public static final String AI_KNOWLEDGE_DOC_NOT_FOUND = "ai.knowledge.doc.not.found";

    /** 资料标题不能为空 */
    public static final String AI_KNOWLEDGE_TITLE_REQUIRED = "ai.knowledge.title.required";

    /** 资料标题不能超过 {0} 字 */
    public static final String AI_KNOWLEDGE_TITLE_TOO_LONG = "ai.knowledge.title.too.long";

    /** 文件ID不能为空 */
    public static final String AI_KNOWLEDGE_FILE_ID_REQUIRED = "ai.knowledge.file.id.required";

    /** 文件不存在或不属于当前用户 */
    public static final String AI_KNOWLEDGE_FILE_INVALID = "ai.knowledge.file.invalid";

    /** 仅支持 {0} 格式的文件 */
    public static final String AI_KNOWLEDGE_UNSUPPORTED_TYPE = "ai.knowledge.unsupported.type";

    /** 文件大小不能超过 {0} MB */
    public static final String AI_KNOWLEDGE_FILE_TOO_LARGE = "ai.knowledge.file.too.large";

    /** 文件内容为空 */
    public static final String AI_KNOWLEDGE_FILE_EMPTY = "ai.knowledge.file.empty";

    /** 读取文件内容失败 */
    public static final String AI_KNOWLEDGE_FILE_READ_FAILED = "ai.knowledge.file.read.failed";

    /** 相同内容的资料已存在，请勿重复上传 */
    public static final String AI_KNOWLEDGE_DUPLICATE = "ai.knowledge.duplicate";

    /** 当前状态不允许该操作（仅待处理/已完成/失败状态可操作） */
    public static final String AI_KNOWLEDGE_STATE_INVALID = "ai.knowledge.state.invalid";

    /** 自定义分隔符不能超过 {0} 字符 */
    public static final String AI_KNOWLEDGE_SEPARATOR_TOO_LONG = "ai.knowledge.separator.too.long";

    /** 最大 token 必须在 {0} 到 {1} 之间 */
    public static final String AI_KNOWLEDGE_MAX_TOKENS_INVALID = "ai.knowledge.max.tokens.invalid";

    /** 自定义分隔符与最大 token 仅支持 TXT 文件 */
    public static final String AI_KNOWLEDGE_TXT_OPTIONS_ONLY_TXT = "ai.knowledge.txt.options.only.txt";

    /** 资料 ID 不能为空 */
    public static final String AI_KNOWLEDGE_DOC_ID_REQUIRED = "ai.knowledge.doc.id.required";
    /** 切片目标长度不合法 */
    public static final String AI_KNOWLEDGE_CHUNK_TARGET_INVALID = "ai.knowledge.chunk.target.invalid";
    /** 切片最大长度不合法 */
    public static final String AI_KNOWLEDGE_CHUNK_MAX_INVALID = "ai.knowledge.chunk.max.invalid";
    /** 切片重叠长度不合法 */
    public static final String AI_KNOWLEDGE_CHUNK_OVERLAP_INVALID = "ai.knowledge.chunk.overlap.invalid";
    /** 末片合并最小长度不合法 */
    public static final String AI_KNOWLEDGE_CHUNK_MIN_INVALID = "ai.knowledge.chunk.min.invalid";
    /** 最大 token 与目标/上限冲突 */
    public static final String AI_KNOWLEDGE_CHUNK_MAX_TOKENS_CONFLICT = "ai.knowledge.chunk.max.tokens.conflict";
    /** 切块参数相互关系不合法 */
    public static final String AI_KNOWLEDGE_CHUNK_CONFIG_INVALID = "ai.knowledge.chunk.config.invalid";
    /** 修改切块参数至少填写一项 */
    public static final String AI_KNOWLEDGE_CHUNK_CONFIG_REQUIRED = "ai.knowledge.chunk.config.required";

    /** 检索内容不能为空 */
    public static final String AI_KNOWLEDGE_QUERY_REQUIRED = "ai.knowledge.query.required";

    /** 检索内容不能超过 {0} 字 */
    public static final String AI_KNOWLEDGE_QUERY_TOO_LONG = "ai.knowledge.query.too.long";

    /** 检索方式取值非法，只支持 LEXICAL / VECTOR / HYBRID */
    public static final String AI_KNOWLEDGE_MODE_INVALID = "ai.knowledge.mode.invalid";

    /** 词项策略取值非法，只支持 BM25 / TS_RANK */
    public static final String AI_KNOWLEDGE_LEXICAL_STRATEGY_INVALID = "ai.knowledge.lexical.strategy.invalid";

    /** TopK 必须在 {0} 到 {1} 之间 */
    public static final String AI_KNOWLEDGE_TOP_K_INVALID = "ai.knowledge.topk.invalid";

    /** 最大距离必须在 0 到 2 之间 */
    public static final String AI_KNOWLEDGE_MAX_DISTANCE_INVALID = "ai.knowledge.max.distance.invalid";

    // 处理失败码展示文案（error_code → 文案，由后端渲染为 errorMessage 返回）

    /** 处理失败码：文件解析失败 */
    public static final String AI_KNOWLEDGE_ERROR_PARSE_FAILED = "ai.knowledge.error.parse.failed";

    /** 处理失败码：未提取到有效文本 */
    public static final String AI_KNOWLEDGE_ERROR_EMPTY_TEXT = "ai.knowledge.error.empty.text";

    /** 处理失败码：内容过长 */
    public static final String AI_KNOWLEDGE_ERROR_TOO_LONG = "ai.knowledge.error.too.long";

    /** 处理失败码：向量化失败 */
    public static final String AI_KNOWLEDGE_ERROR_EMBED_FAILED = "ai.knowledge.error.embed.failed";

    /** 处理失败码：未配置 Embedding 模型 */
    public static final String AI_KNOWLEDGE_ERROR_EMBED_NOT_CONFIGURED = "ai.knowledge.error.embed.not.configured";

    /** 处理失败码：处理已手动停止 */
    public static final String AI_KNOWLEDGE_ERROR_CANCELLED = "ai.knowledge.error.cancelled";

    /** 处理失败码：其他内部错误 */
    public static final String AI_KNOWLEDGE_ERROR_INTERNAL = "ai.knowledge.error.internal";

    // ==================== 管理端：场景路由 ====================

    /** 场景路由不存在 */
    public static final String AI_ROUTE_NOT_FOUND = "ai.route.not.found";

    /** 场景编码不合法 */
    public static final String AI_ROUTE_SCENE_INVALID = "ai.route.scene.invalid";

    /** 场景已配置路由: {0} */
    public static final String AI_ROUTE_EXISTS = "ai.route.exists";

    /** 主提供商不存在: {0} */
    public static final String AI_ROUTE_PROVIDER_NOT_FOUND = "ai.route.provider.not.found";

    /** 主提供商编码不能为空 */
    public static final String AI_ROUTE_PROVIDER_REQUIRED = "ai.route.provider.required";

    /** 场景指定模型不能为空 */
    public static final String AI_ROUTE_MODEL_REQUIRED = "ai.route.model.required";

    /** 场景指定模型不存在或不是 CHAT 模型: {0} */
    public static final String AI_ROUTE_MODEL_NOT_FOUND = "ai.route.model.not.found";

    /** 提供商没有可用于连通性测试的启用 CHAT 模型 */
    public static final String AI_PROVIDER_TEST_NO_MODEL = "ai.provider.test.no.model";

    /** 场景温度超出 0-1 */
    public static final String AI_ROUTE_TEMPERATURE_INVALID = "ai.route.temperature.invalid";

    /** 场景最大 Token 超出允许区间: {0}-{1} */
    public static final String AI_ROUTE_MAX_TOKENS_INVALID = "ai.route.max.tokens.invalid";

    /** 日额度不能为负数 */
    public static final String AI_ROUTE_QUOTA_INVALID = "ai.route.quota.invalid";

    // ==================== C 端会话与消息 ====================

    /** 消息文本不能为空 */
    public static final String AI_MESSAGE_TEXT_REQUIRED = "ai.message.text.required";

    /** 消息文本超过长度上限: {0} */
    public static final String AI_MESSAGE_TEXT_TOO_LONG = "ai.message.text.too.long";

    /** 会话不存在或无权访问 */
    public static final String AI_CONVERSATION_FORBIDDEN = "ai.conversation.forbidden";

    /** 会话正在生成回答或删除中，请稍后再试 */
    public static final String AI_CONVERSATION_BUSY = "ai.conversation.busy";

    /** 重试失败轮次必须携带会话 ID */
    public static final String AI_RETRY_CONVERSATION_REQUIRED = "ai.retry.conversation.required";

    /** 该轮次不可重试（不存在、不属于当前会话、已成功、已有输出或工具调用） */
    public static final String AI_RETRY_NOT_ALLOWED = "ai.retry.not.allowed";

    /** 该轮次重试次数已达上限: {0} */
    public static final String AI_RETRY_LIMIT_EXCEEDED = "ai.retry.limit.exceeded";

    /** AI 服务暂不可用，请稍后再试 */
    public static final String AI_UNAVAILABLE = "ai.unavailable";

    /** 入口预置问题 1：商品适用场景 */
    public static final String AI_PRESET_QUESTION_PRODUCT = "ai.preset.question.product";

    /** 入口预置问题 2：发货与退换 */
    public static final String AI_PRESET_QUESTION_SHIPPING = "ai.preset.question.shipping";

    /** 入口预置问题 3：秒杀规则 */
    public static final String AI_PRESET_QUESTION_SECKILL = "ai.preset.question.seckill";

    /** 会话追踪：会话不存在 */
    public static final String AI_TRACE_CONVERSATION_NOT_FOUND = "ai.trace.conversation.not.found";

    /** 调用账本记录不存在 */
    public static final String AI_TRACE_CALL_RECORD_NOT_FOUND = "ai.trace.call.record.not.found";

    // ==================== 管理端：知识库评测 ====================

    /** 知识库不存在或已删除 */
    public static final String AI_KNOWLEDGE_BASE_NOT_FOUND = "ai.knowledge.base.not.found";

    /** 知识库 ID 不能为空 */
    public static final String AI_KNOWLEDGE_BASE_ID_REQUIRED = "ai.knowledge.base.id.required";

    /** 知识库名称不能为空 */
    public static final String AI_KNOWLEDGE_BASE_NAME_REQUIRED = "ai.knowledge.base.name.required";

    /** 知识库名称不能超过 {0} 字 */
    public static final String AI_KNOWLEDGE_BASE_NAME_TOO_LONG = "ai.knowledge.base.name.too.long";

    /** 知识库名称已存在 */
    public static final String AI_KNOWLEDGE_BASE_NAME_DUPLICATE = "ai.knowledge.base.name.duplicate";

    /** 知识库说明不能超过 {0} 字 */
    public static final String AI_KNOWLEDGE_BASE_DESCRIPTION_TOO_LONG = "ai.knowledge.base.description.too.long";

    /** 知识库可见性不合法 */
    public static final String AI_KNOWLEDGE_BASE_VISIBILITY_INVALID = "ai.knowledge.base.visibility.invalid";

    /** 授权用户 ID 不合法 */
    public static final String AI_KNOWLEDGE_BASE_GRANT_INVALID = "ai.knowledge.base.grant.invalid";

    /** 知识库下仍有资料，请先删除或迁移资料 */
    public static final String AI_KNOWLEDGE_BASE_HAS_DOCS = "ai.knowledge.base.has.docs";

    /** 评测资料 ID 不能为空 */
    public static final String AI_EVALUATION_DOC_ID_REQUIRED = "ai.evaluation.doc.id.required";

    /** 评测范围内没有可用资料 */
    public static final String AI_EVALUATION_SCOPE_EMPTY = "ai.evaluation.scope.empty";

    /** 评测范围参数不合法 */
    public static final String AI_EVALUATION_SCOPE_INVALID = "ai.evaluation.scope.invalid";

    /** 评测模式不合法 */
    public static final String AI_EVALUATION_MODE_INVALID = "ai.evaluation.mode.invalid";

    /** 请选择内置用例或提供自定义用例 JSON */
    public static final String AI_EVALUATION_SUITE_REQUIRED = "ai.evaluation.suite.required";

    /** 评测用例 JSON 不合法或校验未通过 */
    public static final String AI_EVALUATION_SUITE_INVALID = "ai.evaluation.suite.invalid";

    /** 评测资料内容指纹与用例 sourceSha256 不一致 */
    public static final String AI_EVALUATION_SOURCE_MISMATCH = "ai.evaluation.source.mismatch";

    /** 评测资料必须处于 READY 状态 */
    public static final String AI_EVALUATION_DOC_NOT_READY = "ai.evaluation.doc.not.ready";

    /** 评测资料向量模型已过期，请先重新向量化 */
    public static final String AI_EVALUATION_DOC_STALE = "ai.evaluation.doc.stale";

    /** 指定的评测用例 ID 不存在 */
    public static final String AI_EVALUATION_CASE_INVALID = "ai.evaluation.case.invalid";

    /** 评测运行记录不存在 */
    public static final String AI_EVALUATION_RUN_NOT_FOUND = "ai.evaluation.run.not.found";
}
