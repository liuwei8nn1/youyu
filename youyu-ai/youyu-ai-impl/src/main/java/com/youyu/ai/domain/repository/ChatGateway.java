package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;

/**
 * 模型调用网关（端口）：屏蔽具体厂商 SDK，领域层只看到「给配置和参数，返回文本与 usage」。
 * <p>
 * 实现负责客户端的构建与缓存；失败直接抛运行时异常，由应用层决定记账与回滚。
 */
public interface ChatGateway {

    /**
     * 发起一次对话调用。
     *
     * @param config  提供商配置（含解密后的密钥，禁止打印）
     * @param request 模型与提示词
     */
    ChatResult chat(AiProviderConfig config, ChatRequest request);

    /**
     * 连通性探测：用最小请求打一次模型，成功返回结果，失败抛异常。
     */
    ChatResult ping(AiProviderConfig config);
}
