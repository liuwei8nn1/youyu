package com.youyu.ai.infrastructure.external.adapter.agent;

/**
 * 本轮 Agent 执行在 {@code RunnableConfig.metadata} / {@code ModelRequest.context} /
 * {@code ToolCallRequest.context} 中传递的键名。
 * <p>
 * 只放可序列化的基础类型（字符串），不要把采集器对象塞进 metadata / checkpoint。
 */
final class AiRunMetadata {

    static final String TURN_ID = "ai.run.turnId";
    static final String PROVIDER_CODE = "ai.run.providerCode";
    static final String MODEL = "ai.run.model";
    static final String INPUT_PRICE_PER_1K = "ai.run.inputPricePer1k";
    static final String OUTPUT_PRICE_PER_1K = "ai.run.outputPricePer1k";
    static final String MODEL_CALL_STATE = "ai.run.modelCallState";
    /** 生效的思考内容字段 key（厂商默认或 vendor_params 声明） */
    static final String REASONING_KEY = "ai.run.reasoningKey";
    /** 生效的思考内容口径：CUMULATIVE / DELTA，空表示按前缀去重启发式处理 */
    static final String REASONING_MODE = "ai.run.reasoningMode";

    private AiRunMetadata() {
    }
}