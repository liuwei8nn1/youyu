package com.youyu.ai.infrastructure.external.adapter.knowledge;

import com.openai.errors.OpenAIServiceException;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeIngestProgress;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.infrastructure.external.adapter.chat.EmbeddingClientRegistry;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 知识库向量化适配器：封装外部 embedding 调用、重试 / 拆批降级与调用账本。
 * <p>
 * application 只负责检索 / 处理编排（何时调、失败如何降级），客户端构造、HTTP 超时、重试策略、
 * 账本（成功 / 失败都记，失败保留已消耗 token）全部收在这里。
 */
@Slf4j
@Component
public class KnowledgeEmbeddingAdapter {

    /** embedding 重试退避基数（毫秒）：第 1 次 500ms，第 2 次 1500ms */
    private static final long RETRY_BACKOFF_BASE_MS = 500L;

    @Resource
    private EmbeddingClientRegistry embeddingClientRegistry;

    @Resource
    private AiCallRecordRepository callRecordRepository;

    /**
     * 查询向量化：独立超时（query-embed-timeout-ms），失败只记 warn 并返回 null 由调用方降级；
     * 成功 / 失败都进账本（KNOWLEDGE_QUERY）。
     */
    public float[] embedQuery(AiProviderConfig provider, AiModelConfig model, String query, long timeoutMs) {
        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long userId = UserContextHolder.getUserId();
        try {
            EmbeddingClientRegistry.EmbeddingBatchResult result = embeddingClientRegistry.embed(provider, model,
                    List.of(query), timeoutMs);
            float[] vector = result.vectors().isEmpty() ? null : result.vectors().get(0);
            persistRecord(AiCallRecord.success(requestId, userId, KnowledgeErrorCode.SCENE_QUERY,
                    provider.getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING, model.getModelCode(),
                    result.promptTokens(), 0, model.getEmbeddingPricePer1k(), 0,
                    System.currentTimeMillis() - startTime, null, null, traceId));
            return vector;
        } catch (RuntimeException e) {
            log.warn("知识库 query embedding 调用失败，降级为仅词项通道: provider={}, model={}",
                    provider.getProviderCode(), model.getModelCode(), e);
            persistRecord(AiCallRecord.failure(requestId, userId, KnowledgeErrorCode.SCENE_QUERY,
                    provider.getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING, model.getModelCode(),
                    errorCodeOf(e), System.currentTimeMillis() - startTime, null, traceId));
            return null;
        }
    }

    /**
     * ingest 批量向量化 + 账本：按批调用，整篇合并记一条 KNOWLEDGE_INGEST；失败也保留已成功批次的 token。
     * <p>
     * 批次被模型侧以 400 / 413 / 422 拒绝（通常是单请求 token 或批量上限）时，自动拆半重试，
     * 直到单条仍失败才判定整篇 EMBED_FAILED；超时 / 5xx / 429 不拆批，避免把故障放大成 N 次调用。
     */
    public void embedForIngest(Long docId, Long createBy, List<AiKnowledgeChunk> chunks, AiModelConfig model,
                               AiProviderConfig provider, int batchSize, int maxRetries, long startMs,
                               KnowledgeIngestProgress progress) {
        int safeBatchSize = Math.max(1, batchSize);
        int safeRetries = Math.max(0, maxRetries);
        long timeoutMs = Math.max(1000L, provider.getTimeoutMs());
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        IngestAccumulator acc = new IngestAccumulator();
        int total = chunks.size();
        try {
            for (int from = 0; from < total; from += safeBatchSize) {
                int to = Math.min(from + safeBatchSize, total);
                embedRange(docId, chunks, from, to, total, provider, model, safeRetries, timeoutMs, acc, progress);
                progress.afterBatch(to, total);
            }
        } catch (RuntimeException e) {
            persistRecord(AiCallRecord.failureWithUsage(requestId, createBy, KnowledgeErrorCode.SCENE_INGEST,
                    provider.getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING, model.getModelCode(),
                    acc.promptTokens, model.getEmbeddingPricePer1k(), errorCodeOf(e),
                    System.currentTimeMillis() - startMs, traceId));
            if (e instanceof KnowledgeProcessException kpe) {
                throw kpe;
            }
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED,
                    "Embedding failed: docId=" + docId, e);
        }
        persistRecord(AiCallRecord.success(requestId, createBy, KnowledgeErrorCode.SCENE_INGEST,
                provider.getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING, model.getModelCode(),
                acc.promptTokens, 0, model.getEmbeddingPricePer1k(), 0,
                System.currentTimeMillis() - startMs, null, null, traceId));
    }

    private void embedRange(Long docId, List<AiKnowledgeChunk> chunks, int from, int to, int total,
                            AiProviderConfig provider, AiModelConfig model, int maxRetries, long timeoutMs,
                            IngestAccumulator acc, KnowledgeIngestProgress progress) {
        if (!progress.beforeBatch(from, total)) {
            throw cancelled(docId);
        }
        List<String> texts = new ArrayList<>(to - from);
        for (int i = from; i < to; i++) {
            texts.add(chunks.get(i).getContent());
        }
        RuntimeException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                EmbeddingClientRegistry.EmbeddingBatchResult result = embeddingClientRegistry.embed(provider, model,
                        texts, timeoutMs);
                acc.promptTokens += result.promptTokens();
                for (int i = 0; i < texts.size(); i++) {
                    chunks.get(from + i).applyEmbedding(result.vectors().get(i));
                }
                return;
            } catch (RuntimeException e) {
                last = e;
                if (e instanceof KnowledgeProcessException kpe
                        && KnowledgeErrorCode.EMBED_NOT_CONFIGURED.equals(kpe.getErrorCode())) {
                    throw kpe;
                }
                log.warn("知识库 embedding 批次失败: docId={}, attempt={}/{}, from={}, to={}, size={}",
                        docId, attempt + 1, maxRetries + 1, from, to, texts.size(), e);
                if (isBatchRejected(e)) {
                    break;
                }
                if (attempt < maxRetries) {
                    sleepBackoff(attempt);
                }
            }
        }
        if (to - from > 1 && isBatchRejected(last)) {
            int mid = from + (to - from) / 2;
            log.warn("知识库 embedding 批次被拒绝，拆半降级重试: docId={}, from={}, to={}, mid={}",
                    docId, from, to, mid);
            embedRange(docId, chunks, from, mid, total, provider, model, maxRetries, timeoutMs, acc, progress);
            embedRange(docId, chunks, mid, to, total, provider, model, maxRetries, timeoutMs, acc, progress);
            return;
        }
        throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED,
                "Embedding batch failed after retries: docId=" + docId, last);
    }

    private static KnowledgeProcessException cancelled(Long docId) {
        return new KnowledgeProcessException(KnowledgeErrorCode.CANCELLED,
                "Ingest stopped by user: docId=" + docId);
    }

    /**
     * 模型侧判定请求本身不合法（常见于单请求 token / 批量条数超限）：只对 400 / 413 / 422 拆批，其余失败照旧重试 / 失败。
     */
    private static boolean isBatchRejected(RuntimeException e) {
        Throwable current = e;
        while (current != null) {
            if (current instanceof OpenAIServiceException service) {
                int status = service.statusCode();
                if (status == 400 || status == 413 || status == 422) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private void sleepBackoff(int attempt) {
        long sleepMs = RETRY_BACKOFF_BASE_MS * (long) Math.pow(3, attempt);
        try {
            Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED, "Embedding retry interrupted", e);
        }
    }

    private void persistRecord(AiCallRecord record) {
        try {
            callRecordRepository.save(record);
        } catch (Exception e) {
            log.error("知识库 embedding 记账失败: requestId={}", record.getRequestId(), e);
        }
    }

    private static String errorCodeOf(RuntimeException e) {
        if (e instanceof KnowledgeProcessException kpe) {
            return kpe.getErrorCode();
        }
        if (e instanceof com.youyu.common.exception.YouyuException youyuException) {
            return youyuException.code();
        }
        return e.getClass().getSimpleName();
    }

    private static final class IngestAccumulator {
        private int promptTokens;
    }
}
