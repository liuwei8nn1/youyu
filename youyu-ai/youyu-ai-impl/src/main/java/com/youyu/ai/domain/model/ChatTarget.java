package com.youyu.ai.domain.model;

/**
 * 已解析到可执行模型与提供商的调用目标。
 * <p>
 * 模型单价随模型走（不同模型不同价），不再从提供商读取；温度与最大输出可被场景路由覆盖。
 *
 * @param modelId         模型配置 ID（yy_ai_model_config.id），用于查模型级厂商参数
 * @param providerCode    提供商编码
 * @param model           实际执行模型编码
 * @param temperature     温度覆盖；为空时不下发温度参数（由模型自身默认决定）
 * @param maxTokens       最大输出 token 覆盖；为空表示不限制
 * @param inputPricePer1k  输入单价（分/千 token）
 * @param outputPricePer1k 输出单价（分/千 token）
 */
public record ChatTarget(Long modelId, String providerCode, String model, Double temperature, Integer maxTokens,
                         int inputPricePer1k, int outputPricePer1k) {
}