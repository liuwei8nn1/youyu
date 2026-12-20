package com.youyu.ai.infrastructure.external.adapter.chat;

import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.openai.client.OpenAIClient;
import com.openai.client.OpenAIClientImpl;
import com.openai.core.ClientOptions;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 向量模型客户端注册表：按 OpenAI 兼容 {@code /embeddings} 调用，返回 1024 维向量与真实 usage token。
 * <p>
 * 缓存 key 含 {@code provider_code + model_code + providerVersion + modelVersion + timeoutMs}：
 * <ul>
 *   <li>同一提供商切换 embedding 模型时不能命中旧客户端（模型编码在构建时固化）；</li>
 *   <li>查询与 ingest 分开超时（query 默认 5s，ingest 用 provider.timeout_ms），
 *       同一个 {@code ClientOptions} 无法同时满足两种超时，因此 timeout 也进 key；</li>
 *   <li>{@code maxRetries=0}：重试策略由调用方按用途控制（query 不重试，ingest 指数退避 2 次），
 *       避免 SDK 内部重试把查询降级时间悄悄放大。</li>
 * </ul>
 */
@Slf4j
@Component
public class EmbeddingClientRegistry {

    private static final String DEFAULT_BASE_URL = "https://api.openai.com/v1";
    private static final int MAX_CACHED_CLIENTS = 32;
    private static final Duration CLIENT_IDLE_TIMEOUT = Duration.ofMinutes(30);

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    private final Cache<String, OpenAiEmbeddingModel> clients = Caffeine.newBuilder()
            .maximumSize(MAX_CACHED_CLIENTS)
            .expireAfterAccess(CLIENT_IDLE_TIMEOUT)
            .build();

    /**
     * 批量向量化。
     *
     * @param timeoutMs 本次调用的 HTTP 超时（查询传 query-embed-timeout-ms，ingest 传 provider.timeoutMs）
     */
    public EmbeddingBatchResult embed(AiProviderConfig provider, AiModelConfig model, List<String> texts,
                                      long timeoutMs) {
        if (texts == null || texts.isEmpty()) {
            return new EmbeddingBatchResult(List.of(), 0);
        }
        if (provider == null || !provider.usable()) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_NOT_CONFIGURED,
                    "Embedding provider unavailable: " + (provider == null ? "null" : provider.getProviderCode()));
        }
        if (model == null || !model.isEmbedding()) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_NOT_CONFIGURED,
                    "Embedding model is not configured");
        }
        // 不传 dimensions：BAAI/bge-m3 等模型原生输出 1024 维，硅基流动对 dimensions 参数直接返回 400（code=20015）；
        // 维度由 orderedVectors 校验兜底，非 1024 维立即失败。
        OpenAiEmbeddingOptions options = OpenAiEmbeddingOptions.builder()
                .model(model.getModelCode())
                .build();
        OpenAiEmbeddingModel embeddingModel = cachedModel(provider, model, options, timeoutMs);

        EmbeddingResponse response = embeddingModel.call(new EmbeddingRequest(texts, options));
        if (response == null || response.getResults() == null || response.getResults().size() != texts.size()) {
            throw new IllegalStateException("Embedding 返回条数与请求不一致: expected=" + texts.size()
                    + ", actual=" + (response == null || response.getResults() == null
                    ? 0 : response.getResults().size()));
        }
        List<float[]> vectors = orderedVectors(response.getResults(), texts.size());
        int promptTokens = 0;
        if (response.getMetadata() != null && response.getMetadata().getUsage() != null
                && response.getMetadata().getUsage().getPromptTokens() != null) {
            promptTokens = response.getMetadata().getUsage().getPromptTokens();
        }
        return new EmbeddingBatchResult(vectors, promptTokens);
    }

    /**
     * 按 index 严格还原向量顺序：必须恰好覆盖 0..expectedSize-1，index 缺失 / 越界 / 重复 / 向量维度不对都直接拒绝，
     * 避免把向量错位贴到别的切片上（排序不能容忍 index 缺失被当成 0）。
     */
    static List<float[]> orderedVectors(List<Embedding> results, int expectedSize) {
        int dimension = AiModelConfig.EMBEDDING_DIMENSION;
        Embedding[] ordered = new Embedding[expectedSize];
        for (Embedding embedding : results) {
            Integer index = embedding == null ? null : embedding.getIndex();
            if (index == null || index < 0 || index >= expectedSize) {
                throw new IllegalStateException("Embedding 返回下标非法: index=" + index
                        + ", expectedSize=" + expectedSize);
            }
            if (ordered[index] != null) {
                throw new IllegalStateException("Embedding 返回下标重复: index=" + index);
            }
            ordered[index] = embedding;
        }
        List<float[]> vectors = new ArrayList<>(expectedSize);
        for (int i = 0; i < expectedSize; i++) {
            Embedding embedding = ordered[i];
            if (embedding == null) {
                throw new IllegalStateException("Embedding 返回下标缺失: index=" + i);
            }
            float[] output = embedding.getOutput();
            if (output == null || output.length != dimension) {
                throw new IllegalStateException("Embedding 向量维度不匹配: expected=" + dimension
                        + ", actual=" + (output == null ? 0 : output.length));
            }
            vectors.add(output);
        }
        return vectors;
    }

    private OpenAiEmbeddingModel cachedModel(AiProviderConfig provider, AiModelConfig model,
                                             OpenAiEmbeddingOptions options, long timeoutMs) {
        String key = provider.getProviderCode() + "|" + model.getModelCode() + "|"
                + provider.getConfigVersion() + "|" + model.getConfigVersion() + "|" + timeoutMs;
        return clients.asMap().compute(key, (k, old) -> {
            if (old != null) {
                return old;
            }
            String baseUrl = StringUtils.hasText(provider.getBaseUrl()) ? provider.getBaseUrl() : DEFAULT_BASE_URL;
            ClientOptions clientOptions = ClientOptions.builder()
                    .apiKey(provider.getApiKey())
                    .baseUrl(baseUrl)
                    .timeout(Duration.ofMillis(timeoutMs))
                    .maxRetries(0)
                    .httpClient(chatClientRegistry.sharedHttpClient())
                    .build();
            OpenAIClient openAiClient = new OpenAIClientImpl(clientOptions);
            OpenAiEmbeddingModel embeddingModel = OpenAiEmbeddingModel.builder()
                    .openAiClient(openAiClient)
                    .options(options)
                    .observationRegistry(chatClientRegistry.sharedObservationRegistry())
                    .build();
            log.info("Embedding 客户端已构建: provider={}, model={}, timeoutMs={}",
                    provider.getProviderCode(), model.getModelCode(), timeoutMs);
            return embeddingModel;
        });
    }

    /**
     * 批量向量化结果。
     *
     * @param vectors      与输入顺序一致的向量
     * @param promptTokens 模型返回的真实 usage 输入 token（无 usage 时为 0）
     */
    public record EmbeddingBatchResult(List<float[]> vectors, int promptTokens) {
    }
}