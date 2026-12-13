package com.youyu.ai.infrastructure.external.registry;

/**
 * 场景解析结果：provider 为空表示用注册表默认；model 为空表示用 provider 默认模型。
 *
 * @param providerCode 路由指定的提供商，可空
 * @param model        场景级模型覆盖，可空
 * @param temperature  场景级温度覆盖，可空
 * @param maxTokens    场景级最大 token 覆盖，可空
 * @param fallbackCode 降级提供商，可空（AI-05 消费）
 */
public record ResolvedChatTarget(String providerCode, String model, Double temperature, Integer maxTokens,
                                 String fallbackCode) {
}
