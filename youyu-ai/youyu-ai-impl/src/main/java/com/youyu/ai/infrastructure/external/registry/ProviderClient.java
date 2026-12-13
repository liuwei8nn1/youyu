package com.youyu.ai.infrastructure.external.registry;

import org.springframework.ai.chat.client.ChatClient;

/**
 * 解析后的可用客户端。
 *
 * @param client            已构建好的 ChatClient
 * @param providerCode      实际使用的提供商编码（默认 provider 的情况也在这里回填）
 * @param model             该提供商的默认模型
 * @param inputPricePer1k   输入单价（分/千 token），用于成本核算
 * @param outputPricePer1k  输出单价（分/千 token）
 */
public record ProviderClient(ChatClient client, String providerCode, String model,
                             int inputPricePer1k, int outputPricePer1k) {
}
