package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.knowledge.CjkBigram;
import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.infrastructure.external.adapter.chat.EmbeddingClientRegistry;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 知识库检索核心（阶段一）：词项通道（PG 全文）+ 向量通道（pgvector 精确扫描）+ Java 侧 RRF 融合。
 * <p>
 * 检索调试台与阶段二的会话检索共用这一份实现，避免两套逻辑。
 * 查询 embedding 超时 / 未配置 / 调用失败只记 warn 并降级为仅词项通道，不把异常抛给调用方。
 */
@Slf4j
@Service
public class KnowledgeRetriever {

    @Resource
    private KnowledgeProperties properties;

    @Resource
    private AiKnowledgeChunkRepository chunkRepository;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private EmbeddingClientRegistry embeddingClientRegistry;

    @Resource
    private AiCallRecordRepository callRecordRepository;

    public enum SearchMode {
        LEXICAL, VECTOR, HYBRID;

        public static SearchMode of(String value) {
            if (!StringUtils.hasText(value)) {
                return null;
            }
            try {
                return SearchMode.valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    /**
     * 执行一次检索（调试台与阶段二共用）。
     *
     * @param vectorTopK  空则用配置默认值
     * @param lexicalTopK 空则用配置默认值
     * @param fusionTopK  空则用配置默认值
     * @param maxDistance 空则用配置默认值；仅 VECTOR / HYBRID 生效
     * @param docId       可空；非空时只在该资料的切片内检索
     */
    public SearchOutcome search(String query, SearchMode mode, Integer vectorTopK, Integer lexicalTopK,
                                Integer fusionTopK, Double maxDistance, Long docId) {
        return search(query, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance, docId, null);
    }

    /**
     * 执行一次检索；词项策略默认取配置（生产固定），调试台可传入 override 对比两种词项策略。
     */
    public SearchOutcome search(String query, SearchMode mode, Integer vectorTopK, Integer lexicalTopK,
                                Integer fusionTopK, Double maxDistance, Long docId,
                                KnowledgeLexicalStrategy lexicalStrategyOverride) {
        long startNanos = System.nanoTime();
        KnowledgeLexicalStrategy lexicalStrategy = lexicalStrategyOverride != null
                ? lexicalStrategyOverride : properties.getRetrieve().getLexicalStrategy();
        if (lexicalStrategy == null) {
            lexicalStrategy = KnowledgeLexicalStrategy.BM25;
        }
        List<String> queryTokens = resolveQueryTokens(query, lexicalStrategy);
        String embeddingModelKey = null;
        boolean vectorAvailable = false;
        boolean degraded = false;
        long vectorElapsedMs = 0L;
        long lexicalElapsedMs = 0L;
        List<KnowledgeChunkHit> lexicalHits = List.of();
        List<KnowledgeChunkHit> vectorHits = List.of();

        int actualLexicalTopK = lexicalTopK != null ? lexicalTopK : properties.getRetrieve().getLexicalTopK();
        int actualVectorTopK = vectorTopK != null ? vectorTopK : properties.getRetrieve().getVectorTopK();
        int actualFusionTopK = fusionTopK != null ? fusionTopK : properties.getRetrieve().getFusionTopK();
        double actualMaxDistance = maxDistance != null ? maxDistance : properties.getRetrieve().getVectorMaxDistance();

        // 当前启用的向量模型（列表 stale 也按同一口径）
        AiModelConfig embeddingModel = modelCatalog.findEnabledEmbedding().orElse(null);
        if (embeddingModel != null) {
            embeddingModelKey = embeddingModel.embeddingModelKey();
        } else if (mode != SearchMode.LEXICAL) {
            degraded = true;
            log.warn("知识库检索未启用 EMBEDDING 模型，跳过向量通道: mode={}", mode);
        }

        boolean wantLexical = mode == SearchMode.LEXICAL || mode == SearchMode.HYBRID;
        boolean wantVector = mode == SearchMode.VECTOR || mode == SearchMode.HYBRID;

        if (wantLexical && embeddingModelKey != null && !queryTokens.isEmpty()) {
            long lexicalStart = System.nanoTime();
            try {
                if (lexicalStrategy == KnowledgeLexicalStrategy.BIGRAM) {
                    String tsQuery = CjkBigram.toTsQuery(queryTokens);
                    if (!tsQuery.isBlank()) {
                        lexicalHits = chunkRepository.lexicalSearch(tsQuery, embeddingModelKey, docId, actualLexicalTopK);
                    }
                } else {
                    String bm25Query = String.join(" ", queryTokens);
                    lexicalHits = chunkRepository.lexicalBm25Search(bm25Query, embeddingModelKey, docId,
                            actualLexicalTopK);
                }
            } catch (RuntimeException e) {
                log.warn("知识库词项检索失败: strategy={}, query={}", lexicalStrategy, query, e);
                lexicalHits = List.of();
            }
            lexicalElapsedMs = elapsedMs(lexicalStart);
        }

        if (wantVector) {
            long vectorStart = System.nanoTime();
            float[] queryVector = null;
            if (embeddingModel != null) {
                queryVector = embedQuery(query, embeddingModel);
            }
            if (queryVector != null) {
                vectorAvailable = true;
                try {
                    vectorHits = chunkRepository.vectorSearch(AiKnowledgeChunk.formatVector(queryVector),
                            embeddingModelKey, actualMaxDistance, docId, actualVectorTopK);
                } catch (RuntimeException e) {
                    log.warn("知识库向量检索失败: query={}", query, e);
                    vectorHits = List.of();
                }
            } else {
                degraded = true;
            }
            vectorElapsedMs = elapsedMs(vectorStart);
        }

        List<FusedHit> fused = List.of();
        if (mode == SearchMode.HYBRID) {
            // 向量不可用（未配置 / 超时 / 失败）时退化为仅词项通道结果，与线上降级口径一致
            fused = fuse(lexicalHits, vectorHits, actualFusionTopK);
        } else if (mode == SearchMode.VECTOR && vectorAvailable) {
            fused = fuse(List.of(), vectorHits, actualFusionTopK);
        }

        return new SearchOutcome(lexicalStrategy, queryTokens, embeddingModelKey, vectorAvailable, degraded,
                elapsedMs(startNanos), vectorElapsedMs, lexicalElapsedMs,
                lexicalHits, vectorHits, fused);
    }

    /**
     * 按词项策略准备查询词元：BIGRAM 用应用层 CjkBigram；BM25 用数据库 pdb.jieba 分词并过滤纯标点。
     */
    private List<String> resolveQueryTokens(String query, KnowledgeLexicalStrategy strategy) {
        if (strategy == KnowledgeLexicalStrategy.BIGRAM) {
            return CjkBigram.queryTokens(query);
        }
        try {
            String raw = chunkRepository.tokenizeJieba(query);
            if (raw == null || raw.isBlank()) {
                return List.of();
            }
            List<String> tokens = new ArrayList<>();
            for (String part : raw.split("\n")) {
                String token = part.trim();
                if (!token.isEmpty() && hasSearchableChar(token)) {
                    tokens.add(token);
                }
            }
            return tokens;
        } catch (RuntimeException e) {
            log.warn("知识库 jieba 分词失败: query={}", query, e);
            return List.of();
        }
    }

    private static boolean hasSearchableChar(String token) {
        return token.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    /**
     * 融合排序（RRF）：分数 = Σ 1/(rrfK + rank)，rank 从 1 起；只出现在一路的候选也参与计算。
     * 调试台与阶段二共用；单资料限条数 / 字符预算不在这里做（调试要看全貌）。
     */
    public List<FusedHit> fuse(List<KnowledgeChunkHit> lexicalHits, List<KnowledgeChunkHit> vectorHits,
                               int fusionTopK) {
        Map<Long, FusedAccumulator> acc = new LinkedHashMap<>();
        if (lexicalHits != null) {
            for (int i = 0; i < lexicalHits.size(); i++) {
                KnowledgeChunkHit hit = lexicalHits.get(i);
                FusedAccumulator item = acc.computeIfAbsent(hit.getChunkId(),
                        id -> new FusedAccumulator(hit.getChunkId(), hit.getDocId(), hit.getChunkIndex(),
                                hit.getTitle(), hit.getSectionPath(), hit.getContent()));
                if (item.lexicalRank == null) {
                    item.lexicalRank = i + 1;
                }
            }
        }
        if (vectorHits != null) {
            for (int i = 0; i < vectorHits.size(); i++) {
                KnowledgeChunkHit hit = vectorHits.get(i);
                FusedAccumulator item = acc.computeIfAbsent(hit.getChunkId(),
                        id -> new FusedAccumulator(hit.getChunkId(), hit.getDocId(), hit.getChunkIndex(),
                                hit.getTitle(), hit.getSectionPath(), hit.getContent()));
                if (item.vectorRank == null) {
                    item.vectorRank = i + 1;
                }
            }
        }
        int rrfK = Math.max(1, properties.getRetrieve().getRrfK());
        List<FusedHit> result = new ArrayList<>(acc.size());
        for (FusedAccumulator item : acc.values()) {
            double score = (item.lexicalRank == null ? 0.0 : 1.0 / (rrfK + item.lexicalRank))
                    + (item.vectorRank == null ? 0.0 : 1.0 / (rrfK + item.vectorRank));
            result.add(new FusedHit(item.chunkId, item.docId, item.chunkIndex, item.title, item.sectionPath,
                    item.content, score, item.vectorRank, item.lexicalRank));
        }
        result.sort((a, b) -> {
            int cmp = Double.compare(b.rrfScore(), a.rrfScore());
            if (cmp != 0) {
                return cmp;
            }
            int va = a.vectorRank() == null ? Integer.MAX_VALUE : a.vectorRank();
            int vb = b.vectorRank() == null ? Integer.MAX_VALUE : b.vectorRank();
            if (va != vb) {
                return Integer.compare(va, vb);
            }
            int la = a.lexicalRank() == null ? Integer.MAX_VALUE : a.lexicalRank();
            int lb = b.lexicalRank() == null ? Integer.MAX_VALUE : b.lexicalRank();
            if (la != lb) {
                return Integer.compare(la, lb);
            }
            return Long.compare(a.chunkId(), b.chunkId());
        });
        if (result.size() > fusionTopK) {
            return new ArrayList<>(result.subList(0, Math.max(0, fusionTopK)));
        }
        return result;
    }

    /**
     * 查询向量化：独立超时（query-embed-timeout-ms），失败只记 warn 降级；成功 / 失败都进账本（KNOWLEDGE_QUERY）。
     */
    private float[] embedQuery(String query, AiModelConfig model) {
        AiProviderConfig provider;
        try {
            provider = providerCatalog.require(model.getProviderCode());
        } catch (RuntimeException e) {
            log.warn("知识库 query embedding 提供商不可用: provider={}, model={}",
                    model.getProviderCode(), model.getModelCode(), e);
            return null;
        }
        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long userId = UserContextHolder.getUserId();
        try {
            EmbeddingClientRegistry.EmbeddingBatchResult result = embeddingClientRegistry.embed(provider, model,
                    List.of(query), properties.getQueryEmbedTimeoutMs());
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
                    e instanceof com.youyu.common.exception.YouyuException youyuException
                            ? youyuException.code() : e.getClass().getSimpleName(),
                    System.currentTimeMillis() - startTime, null, traceId));
            return null;
        }
    }

    private void persistRecord(AiCallRecord record) {
        try {
            callRecordRepository.save(record);
        } catch (Exception e) {
            log.error("知识库 query embedding 记账失败: requestId={}", record.getRequestId(), e);
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private static final class FusedAccumulator {
        private final long chunkId;
        private final Long docId;
        private final Integer chunkIndex;
        private final String title;
        private final String sectionPath;
        private final String content;
        private Integer lexicalRank;
        private Integer vectorRank;

        private FusedAccumulator(long chunkId, Long docId, Integer chunkIndex, String title, String sectionPath,
                                 String content) {
            this.chunkId = chunkId;
            this.docId = docId;
            this.chunkIndex = chunkIndex;
            this.title = title;
            this.sectionPath = sectionPath;
            this.content = content;
        }
    }

    /** RRF 融合结果项（阶段二按 maxPerDoc / maxContextChars 裁剪后注入 prompt） */
    public record FusedHit(long chunkId, Long docId, Integer chunkIndex, String title, String sectionPath,
                           String content, double rrfScore, Integer vectorRank, Integer lexicalRank) {
    }

    /**
     * 检索完整结果（调试台原样回显；阶段二取 fused 再按上限裁剪）。
     */
    @Getter
    public static final class SearchOutcome {
        private final KnowledgeLexicalStrategy lexicalStrategy;
        private final List<String> queryTokens;
        private final String embeddingModel;
        private final boolean vectorAvailable;
        private final boolean degraded;
        private final long elapsedMs;
        private final long vectorElapsedMs;
        private final long lexicalElapsedMs;
        private final List<KnowledgeChunkHit> lexicalHits;
        private final List<KnowledgeChunkHit> vectorHits;
        private final List<FusedHit> fused;

        public SearchOutcome(KnowledgeLexicalStrategy lexicalStrategy, List<String> queryTokens,
                             String embeddingModel, boolean vectorAvailable, boolean degraded, long elapsedMs,
                             long vectorElapsedMs, long lexicalElapsedMs, List<KnowledgeChunkHit> lexicalHits,
                             List<KnowledgeChunkHit> vectorHits, List<FusedHit> fused) {
            this.lexicalStrategy = lexicalStrategy;
            this.queryTokens = queryTokens;
            this.embeddingModel = embeddingModel;
            this.vectorAvailable = vectorAvailable;
            this.degraded = degraded;
            this.elapsedMs = elapsedMs;
            this.vectorElapsedMs = vectorElapsedMs;
            this.lexicalElapsedMs = lexicalElapsedMs;
            this.lexicalHits = lexicalHits;
            this.vectorHits = vectorHits;
            this.fused = fused;
        }
    }
}