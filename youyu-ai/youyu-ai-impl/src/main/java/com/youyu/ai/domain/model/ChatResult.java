package com.youyu.ai.domain.model;

/**
 * 一次模型调用的结果（usage 取模型返回值，模型没回就记 0，不估算）。
 *
 * @param content          生成文本
 * @param model            实际使用的模型名
 * @param promptTokens     输入 token
 * @param completionTokens 输出 token
 */
public record ChatResult(String content, String model, int promptTokens, int completionTokens) {
}
