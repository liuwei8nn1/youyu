package com.youyu.ai.application.service;

import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.domain.model.AiCallContext;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.model.KnowledgeSearchScope;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.knowledge.TsQueryBuilder;
import com.youyu.ai.infrastructure.external.adapter.knowledge.KnowledgeEmbeddingAdapter;
import com.youyu.basics.api.meta.MetaType;
import com.youyu.basics.api.meta.model.KnowledgeRetrieveConfig;
import com.youyu.basics.sdk.meta.MetaClient;
import jakarta.annotation.Resource;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 知识库检索核心（阶段一）：词项通道（PG 全文）+ 向量通道（pgvector 精确扫描）+ Java 侧 RRF 融合 + 最终注入片段裁剪。
 * <p>
 * 检索调试台与阶段二的会话检索共用这一份实现，避免两套逻辑。
 * 查询 embedding 超时 / 未配置 / 调用失败只记 warn 并降级为仅词项通道，不把异常抛给调用方；
 * 词项通道不依赖 embedding 模型（模型停用 / 切换后 READY 资料仍可被词项命中）。
 */
@Slf4j
@Service
public class KnowledgeRetriever {

    /** 降级 / 失败原因码（调试台与日志共用）：未启用 EMBEDDING 模型 */
    public static final String REASON_NO_EMBEDDING_MODEL = "NO_EMBEDDING_MODEL";
    /** 降级原因：向量模型所属提供商不可用 */
    public static final String REASON_PROVIDER_UNAVAILABLE = "PROVIDER_UNAVAILABLE";
    /** 降级原因：query embedding 调用失败（超时 / 异常） */
    public static final String REASON_QUERY_EMBED_FAILED = "QUERY_EMBED_FAILED";
    /** 降级原因：向量 SQL 执行失败 */
    public static final String REASON_VECTOR_SEARCH_FAILED = "VECTOR_SEARCH_FAILED";
    /** 降级原因：jieba 分词调用失败 */
    public static final String REASON_LEXICAL_TOKENIZE_FAILED = "LEXICAL_TOKENIZE_FAILED";
    /** 降级原因：词项 SQL 执行失败 */
    public static final String REASON_LEXICAL_SEARCH_FAILED = "LEXICAL_SEARCH_FAILED";

    /** 生产词项通道固定策略（调试台仍可传 lexicalStrategyOverride 对比） */
    public static final KnowledgeLexicalStrategy DEFAULT_LEXICAL_STRATEGY = KnowledgeLexicalStrategy.BM25;
    /** RRF 平滑常数（标准取值 60）：融合分数 = Σ 1/(k + rank) */
    private static final int RRF_K = 60;

    @Resource
    private MetaClient metaClient;

    /** 只取 query embedding 超时等部署运行参数；检索调优参数走 {@link MetaClient} */
    @Resource
    private KnowledgeProperties properties;

    @Resource
    private AiKnowledgeChunkRepository chunkRepository;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private KnowledgeEmbeddingAdapter embeddingAdapter;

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
     * @param vectorTopK  空则用检索调优配置默认值
     * @param lexicalTopK 空则用检索调优配置默认值
     * @param fusionTopK  空则用检索调优配置默认值
     * @param maxDistance 空则用检索调优配置默认值；仅 VECTOR / HYBRID 生效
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
        return searchInternal(query, null, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance,
                scopeOfDoc(docId), lexicalStrategyOverride, AiCallContext.NONE);
    }

    /** 管理端调试：可同时按资料 / 知识库 / 权限范围过滤（显式范围不受普通用户 ACL 限制）。 */
    public SearchOutcome search(String query, SearchMode mode, Integer vectorTopK, Integer lexicalTopK,
                                Integer fusionTopK, Double maxDistance, KnowledgeSearchScope scope,
                                KnowledgeLexicalStrategy lexicalStrategyOverride) {
        return searchInternal(query, null, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance,
                scope == null ? KnowledgeSearchScope.all() : scope, lexicalStrategyOverride, AiCallContext.NONE);
    }

    /**
     * 执行一次检索（阶段二会话检索）：向量通道用改写后的 query，词项通道优先用模型给出的关键词；
     * 关键词为空或过滤后为空时回退到对 query 做 jieba 分词。
     */
    public SearchOutcome search(String query, List<String> lexicalKeywords, SearchMode mode,
                                Integer vectorTopK, Integer lexicalTopK, Integer fusionTopK,
                                Double maxDistance, Long docId) {
        return search(query, lexicalKeywords, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance, docId,
                AiCallContext.NONE);
    }

    /** 会话检索重载：query embedding 的调用账本归属到本轮 conversationId / turnId */
    public SearchOutcome search(String query, List<String> lexicalKeywords, SearchMode mode,
                                Integer vectorTopK, Integer lexicalTopK, Integer fusionTopK,
                                Double maxDistance, Long docId, AiCallContext context) {
        return searchInternal(query, lexicalKeywords, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance,
                scopeOfDoc(docId), null, context);
    }

    /**
     * 带检索范围的会话检索：普通用户 RAG 传权限范围（必填 allowedKbIds），评测/调试传显式资料或知识库范围。
     */
    public SearchOutcome search(String query, List<String> lexicalKeywords, SearchMode mode,
                                Integer vectorTopK, Integer lexicalTopK, Integer fusionTopK,
                                Double maxDistance, KnowledgeSearchScope scope, AiCallContext context) {
        return searchInternal(query, lexicalKeywords, mode, vectorTopK, lexicalTopK, fusionTopK, maxDistance,
                scope == null ? KnowledgeSearchScope.all() : scope, null, context);
    }

    private static KnowledgeSearchScope scopeOfDoc(Long docId) {
        return docId == null ? KnowledgeSearchScope.all() : KnowledgeSearchScope.ofDoc(docId);
    }

    private SearchOutcome searchInternal(String query, List<String> lexicalKeywords, SearchMode mode,
                                         Integer vectorTopK, Integer lexicalTopK, Integer fusionTopK,
                                         Double maxDistance, KnowledgeSearchScope scope,
                                         KnowledgeLexicalStrategy lexicalStrategyOverride,
                                         AiCallContext context) {
        long startNanos = System.nanoTime();
        AiCallContext effectiveContext = context == null ? AiCallContext.NONE : context;
        KnowledgeRetrieveConfig config = retrieveConfig();
        KnowledgeLexicalStrategy lexicalStrategy = lexicalStrategyOverride != null
                ? lexicalStrategyOverride : DEFAULT_LEXICAL_STRATEGY;
        // 没有可检索知识库时直接返回空结果，不调用 embedding，也不触发词项 SQL。
        if (scope.noAccess()) {
            return new SearchOutcome(lexicalStrategy, List.of(), null, true, null, true, null, false,
                    elapsedMs(startNanos), 0L, 0L, List.of(), List.of(), List.of(), List.of());
        }
        TokenizeOutcome tokenize = resolveQueryTokens(query, lexicalKeywords, lexicalStrategy,
                stopwordSet(config));
        List<String> queryTokens = tokenize.tokens();
        String embeddingModelKey = null;
        boolean lexicalAvailable = false;
        String lexicalError = null;
        boolean vectorAvailable = false;
        String vectorError = null;
        long vectorElapsedMs = 0L;
        long lexicalElapsedMs = 0L;
        List<KnowledgeChunkHit> lexicalHits = List.of();
        List<KnowledgeChunkHit> vectorHits = List.of();

        int actualLexicalTopK = lexicalTopK != null ? lexicalTopK : config.getLexicalTopK();
        int actualVectorTopK = vectorTopK != null ? vectorTopK : config.getVectorTopK();
        int actualFusionTopK = fusionTopK != null ? fusionTopK : config.getFusionTopK();
        double actualMaxDistance = maxDistance != null ? maxDistance : config.getVectorMaxDistance();

        // 当前启用的向量模型（列表 stale 也按同一口径）
        AiModelConfig embeddingModel = modelCatalog.findEnabledEmbedding().orElse(null);
        if (embeddingModel != null) {
            embeddingModelKey = embeddingModel.embeddingModelKey();
        }

        boolean wantLexical = mode == SearchMode.LEXICAL || mode == SearchMode.HYBRID;
        boolean wantVector = mode == SearchMode.VECTOR || mode == SearchMode.HYBRID;

        if (wantLexical) {
            long lexicalStart = System.nanoTime();
            if (tokenize.failed()) {
                lexicalError = REASON_LEXICAL_TOKENIZE_FAILED;
            } else if (!queryTokens.isEmpty()) {
                try {
                    if (lexicalStrategy == KnowledgeLexicalStrategy.TS_RANK) {
                        String tsQuery = TsQueryBuilder.orQuery(queryTokens);
                        if (!tsQuery.isBlank()) {
                            lexicalHits = chunkRepository.lexicalTsRankSearch(tsQuery, scope.docId(), scope.kbId(),
                                    scope.allowedKbIds(), actualLexicalTopK);
                        }
                    } else {
                        String bm25Query = String.join(" ", queryTokens);
                        lexicalHits = chunkRepository.lexicalBm25Search(bm25Query, scope.docId(), scope.kbId(),
                                scope.allowedKbIds(), actualLexicalTopK);
                    }
                } catch (RuntimeException e) {
                    log.warn("知识库词项检索失败: strategy={}, query={}", lexicalStrategy, query, e);
                    lexicalHits = List.of();
                    lexicalError = REASON_LEXICAL_SEARCH_FAILED;
                }
            }
            lexicalElapsedMs = elapsedMs(lexicalStart);
            lexicalAvailable = lexicalError == null;
        }

        if (wantVector) {
            long vectorStart = System.nanoTime();
            float[] queryVector = null;
            if (embeddingModel == null) {
                vectorError = REASON_NO_EMBEDDING_MODEL;
                log.warn("知识库检索未启用 EMBEDDING 模型，跳过向量通道: mode={}", mode);
            } else {
                AiProviderConfig provider = resolveProvider(embeddingModel);
                if (provider == null) {
                    vectorError = REASON_PROVIDER_UNAVAILABLE;
                } else {
                    queryVector = embeddingAdapter.embedQuery(provider, embeddingModel, query,
                            properties.getQueryEmbedTimeoutMs(), effectiveContext);
                    if (queryVector == null) {
                        vectorError = REASON_QUERY_EMBED_FAILED;
                    }
                }
            }
            if (queryVector != null) {
                try {
                    vectorHits = chunkRepository.vectorSearch(AiKnowledgeChunk.formatVector(queryVector),
                            embeddingModelKey, actualMaxDistance, scope.docId(), scope.kbId(),
                            scope.allowedKbIds(), actualVectorTopK);
                    vectorAvailable = true;
                } catch (RuntimeException e) {
                    log.warn("知识库向量检索失败: query={}", query, e);
                    vectorHits = List.of();
                    vectorError = REASON_VECTOR_SEARCH_FAILED;
                }
            }
            vectorElapsedMs = elapsedMs(vectorStart);
        }
        boolean degraded = lexicalError != null || vectorError != null;

        List<FusedHit> fused = List.of();
        if (mode == SearchMode.HYBRID) {
            // 向量不可用（未配置 / 超时 / 失败）时退化为仅词项通道结果，与线上降级口径一致
            fused = fuse(lexicalHits, vectorHits, actualFusionTopK);
        } else if (mode == SearchMode.VECTOR && vectorAvailable) {
            fused = fuse(List.of(), vectorHits, actualFusionTopK);
        }
        List<FusedHit> selected = selectForContext(fused, config);

        return new SearchOutcome(lexicalStrategy, queryTokens, embeddingModelKey, lexicalAvailable, lexicalError,
                vectorAvailable, vectorError, degraded, elapsedMs(startNanos), vectorElapsedMs, lexicalElapsedMs,
                lexicalHits, vectorHits, fused, selected);
    }

    /**
     * 词项通道查询词元：优先使用 LLM 规划器给出的关键词（过滤标点 / 停用词、去重）；
     * 未提供或过滤后为空时统一用数据库 pdb.jieba 对 query 分词。
     */
    private TokenizeOutcome resolveQueryTokens(String query, List<String> lexicalKeywords,
                                               KnowledgeLexicalStrategy strategy, Set<String> stopwords) {
        if (lexicalKeywords != null && !lexicalKeywords.isEmpty()) {
            List<String> keywords = filterTokens(lexicalKeywords, stopwords);
            if (!keywords.isEmpty()) {
                return new TokenizeOutcome(keywords, false);
            }
        }
        try {
            String raw = chunkRepository.tokenizeJieba(query);
            if (raw == null || raw.isBlank()) {
                return new TokenizeOutcome(List.of(), false);
            }
            return new TokenizeOutcome(filterTokens(List.of(raw.split("\n")), stopwords), false);
        } catch (RuntimeException e) {
            log.warn("知识库 jieba 分词失败: strategy={}, query={}", strategy, query, e);
            return new TokenizeOutcome(List.of(), true);
        }
    }

    private static List<String> filterTokens(List<String> rawTokens, Set<String> stopwords) {
        LinkedHashSet<String> tokens = new LinkedHashSet<>();
        for (String raw : rawTokens) {
            if (raw == null) {
                continue;
            }
            String token = raw.trim();
            if (!token.isEmpty() && hasSearchableChar(token)
                    && !stopwords.contains(token.toLowerCase(Locale.ROOT))) {
                tokens.add(token);
            }
        }
        return new ArrayList<>(tokens);
    }

    private Set<String> stopwordSet(KnowledgeRetrieveConfig config) {
        Set<String> stopwords = new HashSet<>();
        for (String word : config.getStopwords()) {
            stopwords.add(word.trim().toLowerCase(Locale.ROOT));
        }
        return stopwords;
    }

    /**
     * 读取平台默认层的检索调优配置（yy_meta，MetaClient 本地缓存 + 广播失效）。
     * <p>
     * 未配置（MetaClient 约定返回 {@code null}，含远程不可达）时用代码默认值；
     * 反序列化 / 类型漂移等异常不在这里吞掉，直接上抛暴露问题（写入侧已校验，出现即代码 / 数据异常）。
     */
    private KnowledgeRetrieveConfig retrieveConfig() {
        KnowledgeRetrieveConfig config = metaClient.getDefault(MetaType.AI_KNOWLEDGE_RETRIEVE);
        return config != null ? config : new KnowledgeRetrieveConfig();
    }

    private AiProviderConfig resolveProvider(AiModelConfig model) {
        try {
            return providerCatalog.require(model.getProviderCode());
        } catch (RuntimeException e) {
            log.warn("知识库 query embedding 提供商不可用: provider={}, model={}",
                    model.getProviderCode(), model.getModelCode(), e);
            return null;
        }
    }

    private static boolean hasSearchableChar(String token) {
        return token.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    /**
     * 融合排序（RRF）：分数 = Σ 1/(rrfK + rank)，rank 从 1 起；只出现在一路的候选也参与计算。
     * 调试台与阶段二共用；单资料限条数 / 字符预算由 {@link #selectForContext} 单独做（调试要看全貌）。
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
        List<FusedHit> result = new ArrayList<>(acc.size());
        for (FusedAccumulator item : acc.values()) {
            double score = (item.lexicalRank == null ? 0.0 : 1.0 / (RRF_K + item.lexicalRank))
                    + (item.vectorRank == null ? 0.0 : 1.0 / (RRF_K + item.vectorRank));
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
     * 最终注入片段裁剪（阶段一检索核心提供，调试台回显与阶段二 prompt 注入共用）：
     * 按 RRF 顺序逐个加入，同一资料最多 {@code maxPerDoc} 条，总字数不超过 {@code maxContextChars}；
     * 超预算的切片跳过（不截断正文），保持 RRF 顺序。
     */
    public List<FusedHit> selectForContext(List<FusedHit> fused) {
        if (fused == null || fused.isEmpty()) {
            return List.of();
        }
        return selectForContext(fused, retrieveConfig());
    }

    private List<FusedHit> selectForContext(List<FusedHit> fused, KnowledgeRetrieveConfig config) {
        if (fused == null || fused.isEmpty()) {
            return List.of();
        }
        int maxPerDoc = config.getMaxPerDoc();
        int maxContextChars = config.getMaxContextChars();
        Map<Long, Integer> docCounts = new HashMap<>();
        List<FusedHit> selected = new ArrayList<>();
        int usedChars = 0;
        for (FusedHit hit : fused) {
            int docCount = hit.docId() == null ? 0 : docCounts.getOrDefault(hit.docId(), 0);
            if (docCount >= maxPerDoc) {
                continue;
            }
            int chars = hit.content() == null ? 0 : hit.content().codePointCount(0, hit.content().length());
            if (usedChars + chars > maxContextChars) {
                continue;
            }
            selected.add(hit);
            usedChars += chars;
            if (hit.docId() != null) {
                docCounts.put(hit.docId(), docCount + 1);
            }
        }
        return selected;
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }

    private record TokenizeOutcome(List<String> tokens, boolean failed) {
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

    /** RRF 融合结果项（{@link #selectForContext} 按 maxPerDoc / maxContextChars 裁剪后注入 prompt） */
    public record FusedHit(long chunkId, Long docId, Integer chunkIndex, String title, String sectionPath,
                           String content, double rrfScore, Integer vectorRank, Integer lexicalRank) {
    }

    /**
     * 检索完整结果：通道明细与 fused 不裁剪（调试台看全貌），selected 是按配置裁剪后的最终注入片段。
     */
    @Getter
    public static final class SearchOutcome {
        private final KnowledgeLexicalStrategy lexicalStrategy;
        private final List<String> queryTokens;
        private final String embeddingModel;
        private final boolean lexicalAvailable;
        private final String lexicalError;
        private final boolean vectorAvailable;
        private final String vectorError;
        private final boolean degraded;
        private final long elapsedMs;
        private final long vectorElapsedMs;
        private final long lexicalElapsedMs;
        private final List<KnowledgeChunkHit> lexicalHits;
        private final List<KnowledgeChunkHit> vectorHits;
        private final List<FusedHit> fused;
        private final List<FusedHit> selected;

        public SearchOutcome(KnowledgeLexicalStrategy lexicalStrategy, List<String> queryTokens,
                             String embeddingModel, boolean lexicalAvailable, String lexicalError,
                             boolean vectorAvailable, String vectorError, boolean degraded, long elapsedMs,
                             long vectorElapsedMs, long lexicalElapsedMs, List<KnowledgeChunkHit> lexicalHits,
                             List<KnowledgeChunkHit> vectorHits, List<FusedHit> fused, List<FusedHit> selected) {
            this.lexicalStrategy = lexicalStrategy;
            this.queryTokens = queryTokens;
            this.embeddingModel = embeddingModel;
            this.lexicalAvailable = lexicalAvailable;
            this.lexicalError = lexicalError;
            this.vectorAvailable = vectorAvailable;
            this.vectorError = vectorError;
            this.degraded = degraded;
            this.elapsedMs = elapsedMs;
            this.vectorElapsedMs = vectorElapsedMs;
            this.lexicalElapsedMs = lexicalElapsedMs;
            this.lexicalHits = lexicalHits;
            this.vectorHits = vectorHits;
            this.fused = fused;
            this.selected = selected;
        }
    }
}