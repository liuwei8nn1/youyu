package com.youyu.ai.domain.model;

/**
 * 一次模型调用的入参（与具体厂商/SDK 无关）。
 *
 * @param model       实际下发的模型名
 * @param temperature 温度，可空
 * @param maxTokens   最大 token，可空
 * @param prompt      提示词
 */
public record ChatRequest(String model, Double temperature, Integer maxTokens, String prompt) {
}
