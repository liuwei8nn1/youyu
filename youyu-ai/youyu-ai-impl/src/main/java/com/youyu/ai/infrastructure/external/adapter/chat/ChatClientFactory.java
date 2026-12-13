package com.youyu.ai.infrastructure.external.adapter.chat;

import com.youyu.ai.domain.model.AiProviderConfig;
import org.springframework.ai.chat.client.ChatClient;

/**
 * ChatClient 构建工厂（测试可替换：单测注入返回 Mock 模型的实现，不打真实网络）。
 */
public interface ChatClientFactory {

    /**
     * 按提供商配置构建 ChatClient。
     *
     * @param config 提供商配置（含解密后的 api_key，禁止打印）
     */
    ChatClient create(AiProviderConfig config);
}
