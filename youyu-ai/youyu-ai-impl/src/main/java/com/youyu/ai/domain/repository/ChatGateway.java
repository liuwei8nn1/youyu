package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;
import com.youyu.ai.domain.model.StreamChunk;

import java.util.function.Consumer;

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
     * 流式对话：每收到一个文本片段回调 {@code onChunk}，全部结束后方法返回。
     * <p>
     * usage 处理约定：末块可能回 usage（经 {@link StreamChunk#completionTokens()} 承载），
     * 没回时上层用片段累加兜底，不估算。首 token 之前抛异常可被上层转成 HTTP 错误；
     * 首 token 之后抛异常只能由上层发 {@code error} 事件。
     *
     * @param config   提供商配置（含解密后的密钥，禁止打印）
     * @param request  模型与提示词
     * @param onChunk  片段回调（按到达顺序调用）
     */
    void chatStream(AiProviderConfig config, ChatRequest request, Consumer<StreamChunk> onChunk);

    /**
     * 连通性探测：用最小请求打一次模型，成功返回结果，失败抛异常。
     */
    ChatResult ping(AiProviderConfig config);
}
