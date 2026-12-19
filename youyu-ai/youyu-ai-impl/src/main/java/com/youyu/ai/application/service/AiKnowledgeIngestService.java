package com.youyu.ai.application.service;

import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.knowledge.CjkBigram;
import com.youyu.ai.domain.service.knowledge.MarkdownChunker;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.domain.service.normalize.NormalizedDocument;
import com.youyu.ai.infrastructure.external.adapter.chat.EmbeddingClientRegistry;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 知识库资料处理链路（应用服务）：回源 / 归一化 / 切块 / bigram / embedding / 事务替换切片。
 * <p>
 * 由 {@code AiKnowledgeIngestTask} 认领 PROCESSING 后调用 {@link #process(Long)}；在虚拟线程里执行，
 * 网络等待（取文件、embedding）全部在数据库事务之外，只有最后的「删旧切片 + 插新切片 + 写 READY」在短事务内完成。
 * 失败恢复：{@code chunk_count > 0} 恢复 READY（保留旧切片），否则 FAILED；都写 error_code，原始异常只进日志。
 */
@Slf4j
@Service
public class AiKnowledgeIngestService {

    /** 有效字符下限（去空白），低于此值视为没有可提取文本 */
    private static final int MIN_EFFECTIVE_CHARS = 20;

    /** embedding 重试退避基数（毫秒）：第 1 次 500ms，第 2 次 1500ms */
    private static final long RETRY_BACKOFF_BASE_MS = 500L;

    @Resource
    private KnowledgeProperties properties;

    @Resource
    private AiKnowledgeDocRepository docRepository;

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

    @Resource
    private DocumentNormalizerRegistry normalizerRegistry;

    @Resource
    private FileFeignClient fileFeignClient;

    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 超时收尾：PROCESSING 超过阈值（进程被杀留下的孤儿）→ chunk_count>0 ? READY : FAILED，error_code=TIMEOUT。
     */
    public int reapTimeout() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime deadline = now.minusMinutes(properties.getProcessTimeoutMinutes());
        int reaped = docRepository.reapTimeout(deadline, now);
        if (reaped > 0) {
            log.warn("已收尾 {} 条超时知识库资料（PROCESSING → READY/FAILED, TIMEOUT）", reaped);
        }
        return reaped;
    }

    /**
     * 认领 PENDING 资料（数量 = 空闲工作槽位），提交后立即交给虚拟线程执行。
     */
    public List<Long> claimPending(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        return docRepository.claimPending(limit, LocalDateTime.now());
    }

    /**
     * 处理一条已认领（PROCESSING）的资料。
     * <p>
     * 重做动作按现状确定性分支（不新增模式列）：
     * <ul>
     *   <li>raw_text 为空：回源文件 → 归一化 → 切块 → embedding；</li>
     *   <li>raw_text 非空且 chunk_config_hash 不一致（或没有切片）：用 raw_text 重切 → embedding；</li>
     *   <li>raw_text 非空、指纹一致且已有切片（reprocess / reembed）：读现有切片正文只重算向量。</li>
     * </ul>
     */
    public void process(Long docId) {
        AiKnowledgeDoc doc = docRepository.findById(docId).orElse(null);
        if (doc == null || !AiKnowledgeDoc.STATUS_PROCESSING.equals(doc.getStatus())) {
            log.info("知识库资料不在 PROCESSING 状态，跳过处理: docId={}", docId);
            return;
        }
        long startMs = System.currentTimeMillis();
        try {
            EmbeddingTarget target = resolveEmbeddingTarget();
            String currentConfigHash = properties.chunkConfigHash();
            String rawText = doc.getRawText();
            List<AiKnowledgeChunk> chunks;

            boolean needRechunk = rawText == null
                    || !currentConfigHash.equals(doc.getChunkConfigHash())
                    || chunkRepository.countByDocId(docId) == 0;
            if (needRechunk) {
                if (rawText == null) {
                    byte[] bytes = fetchFileContent(doc);
                    NormalizedDocument normalized = normalizerRegistry.normalize(doc.getFileExt(), bytes,
                            doc.getTitle());
                    if (normalized.charCount() < MIN_EFFECTIVE_CHARS) {
                        throw new KnowledgeProcessException(KnowledgeErrorCode.EMPTY_TEXT,
                                "No effective text extracted: docId=" + docId + ", chars=" + normalized.charCount());
                    }
                    if (normalized.charCount() > properties.getMaxDocChars()) {
                        throw new KnowledgeProcessException(KnowledgeErrorCode.TOO_LONG,
                                "Document too long: docId=" + docId + ", chars=" + normalized.charCount());
                    }
                    rawText = normalized.markdown();
                }
                List<MarkdownChunker.ChunkDraft> drafts = MarkdownChunker.chunk(rawText, chunkConfig());
                if (drafts.isEmpty()) {
                    throw new KnowledgeProcessException(KnowledgeErrorCode.EMPTY_TEXT,
                            "Chunker produced no chunk: docId=" + docId);
                }
                chunks = new ArrayList<>(drafts.size());
                for (int i = 0; i < drafts.size(); i++) {
                    MarkdownChunker.ChunkDraft draft = drafts.get(i);
                    chunks.add(AiKnowledgeChunk.draft(docId, i, doc.getTitle(), draft.sectionPath(), draft.content(),
                            CjkBigram.bigramText(draft.sectionPath(), draft.content())));
                }
                log.info("知识库资料已切块: docId={}, chunks={}, fromRawText={}", docId, chunks.size(),
                        doc.getRawText() != null);
            } else {
                List<AiKnowledgeChunk> existing = chunkRepository.findByDocId(docId);
                chunks = new ArrayList<>(existing.size());
                for (AiKnowledgeChunk old : existing) {
                    chunks.add(AiKnowledgeChunk.draft(docId, old.getChunkIndex(), old.getTitle(),
                            old.getSectionPath(), old.getContent(), old.getContentBigram()));
                }
                log.info("知识库资料仅重算向量: docId={}, chunks={}", docId, chunks.size());
            }

            embedChunks(doc, chunks, target, startMs);
            replaceChunksAndMarkReady(docId, chunks, rawText, currentConfigHash,
                    target.model().embeddingModelKey());
            log.info("知识库资料处理完成: docId={}, chunks={}, model={}, costMs={}", docId, chunks.size(),
                    target.model().embeddingModelKey(), System.currentTimeMillis() - startMs);
        } catch (DocStateChangedException e) {
            // 资料已被删除或状态被改：事务已回滚，不覆盖别人的状态
            log.warn("知识库资料处理提交时状态已变更，回滚切片写入: docId={}", docId);
        } catch (KnowledgeProcessException e) {
            failDoc(docId, e.getErrorCode(), e);
        } catch (Exception e) {
            log.error("知识库资料处理异常: docId={}", docId, e);
            failDoc(docId, KnowledgeErrorCode.INTERNAL_ERROR, e);
        }
    }

    private MarkdownChunker.ChunkConfig chunkConfig() {
        KnowledgeProperties.Chunk c = properties.getChunk();
        return new MarkdownChunker.ChunkConfig(c.getTargetChars(), c.getMaxChars(), c.getOverlapChars(),
                c.getMinChars());
    }

    private byte[] fetchFileContent(AiKnowledgeDoc doc) {
        byte[] bytes;
        try {
            bytes = fileFeignClient.content(doc.getFileId());
        } catch (RuntimeException e) {
            log.warn("知识库资料回源文件失败: docId={}, fileId={}", doc.getId(), doc.getFileId(), e);
            throw new KnowledgeProcessException(KnowledgeErrorCode.PARSE_FAILED,
                    "Failed to fetch source file: docId=" + doc.getId(), e);
        }
        if (bytes == null || bytes.length == 0) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMPTY_TEXT,
                    "Source file is empty: docId=" + doc.getId());
        }
        return bytes;
    }

    private EmbeddingTarget resolveEmbeddingTarget() {
        AiModelConfig model = modelCatalog.findEnabledEmbedding()
                .orElseThrow(() -> new KnowledgeProcessException(KnowledgeErrorCode.EMBED_NOT_CONFIGURED,
                        "No enabled EMBEDDING model"));
        AiProviderConfig provider;
        try {
            provider = providerCatalog.require(model.getProviderCode());
        } catch (RuntimeException e) {
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_NOT_CONFIGURED,
                    "Embedding provider unavailable: " + model.getProviderCode(), e);
        }
        return new EmbeddingTarget(model, provider);
    }

    /**
     * 分批 embedding + 按批重试（指数退避）；整篇失败置 EMBED_FAILED，不写任何切片。
     * 一次处理合并记一条 KNOWLEDGE_INGEST 账本（无论成功或失败）。
     */
    private void embedChunks(AiKnowledgeDoc doc, List<AiKnowledgeChunk> chunks, EmbeddingTarget target,
                             long startMs) {
        int batchSize = Math.max(1, properties.getEmbeddingBatchSize());
        int maxRetries = Math.max(0, properties.getEmbeddingMaxRetries());
        int promptTokens = 0;
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        try {
            for (int from = 0; from < chunks.size(); from += batchSize) {
                int to = Math.min(from + batchSize, chunks.size());
                List<AiKnowledgeChunk> batch = chunks.subList(from, to);
                List<String> texts = batch.stream().map(AiKnowledgeChunk::getContent).toList();
                EmbeddingClientRegistry.EmbeddingBatchResult result = embedBatchWithRetry(
                        target, texts, maxRetries, doc.getId());
                promptTokens += result.promptTokens();
                for (int i = 0; i < batch.size(); i++) {
                    batch.get(i).applyEmbedding(result.vectors().get(i));
                }
            }
        } catch (RuntimeException e) {
            persistRecord(AiCallRecord.failure(requestId, doc.getCreateBy(), KnowledgeErrorCode.SCENE_INGEST,
                    target.provider().getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING,
                    target.model().getModelCode(), errorCodeOf(e),
                    System.currentTimeMillis() - startMs, null, traceId));
            if (e instanceof KnowledgeProcessException kpe) {
                throw kpe;
            }
            throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED,
                    "Embedding failed: docId=" + doc.getId(), e);
        }
        persistRecord(AiCallRecord.success(requestId, doc.getCreateBy(), KnowledgeErrorCode.SCENE_INGEST,
                target.provider().getProviderCode(), KnowledgeErrorCode.CALL_TYPE_EMBEDDING,
                target.model().getModelCode(), promptTokens, 0,
                target.model().getEmbeddingPricePer1k(), 0,
                System.currentTimeMillis() - startMs, null, null, traceId));
    }

    private EmbeddingClientRegistry.EmbeddingBatchResult embedBatchWithRetry(EmbeddingTarget target,
                                                                             List<String> texts, int maxRetries,
                                                                             Long docId) {
        long timeoutMs = Math.max(1000L, target.provider().getTimeoutMs());
        RuntimeException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                return embeddingClientRegistry.embed(target.provider(), target.model(), texts, timeoutMs);
            } catch (RuntimeException e) {
                last = e;
                if (e instanceof KnowledgeProcessException kpe
                        && KnowledgeErrorCode.EMBED_NOT_CONFIGURED.equals(kpe.getErrorCode())) {
                    throw kpe;
                }
                log.warn("知识库 embedding 批次失败: docId={}, attempt={}/{}, size={}",
                        docId, attempt + 1, maxRetries + 1, texts.size(), e);
                if (attempt < maxRetries) {
                    sleepBackoff(attempt);
                }
            }
        }
        throw new KnowledgeProcessException(KnowledgeErrorCode.EMBED_FAILED,
                "Embedding batch failed after retries: docId=" + docId, last);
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

    /**
     * 单事务：删旧切片 → 插新切片 → 条件更新 doc 为 READY（带 raw_text / chunk_config_hash）。
     * UPDATE 命中 0 行（资料被删或状态被改）抛 {@link DocStateChangedException} 回滚整个事务，不留孤儿切片。
     */
    private void replaceChunksAndMarkReady(Long docId, List<AiKnowledgeChunk> chunks, String rawText,
                                           String chunkConfigHash, String embeddingModel) {
        transactionTemplate.executeWithoutResult(status -> {
            chunkRepository.deleteByDocId(docId);
            chunkRepository.batchInsert(chunks);
            int updated = docRepository.markReady(docId, chunks.size(), embeddingModel, rawText,
                    chunkConfigHash, LocalDateTime.now());
            if (updated == 0) {
                throw new DocStateChangedException();
            }
        });
    }

    private void failDoc(Long docId, String errorCode, Exception cause) {
        try {
            int updated = docRepository.recoverOnFailure(docId, errorCode, LocalDateTime.now());
            if (updated > 0) {
                log.warn("知识库资料处理失败: docId={}, errorCode={}", docId, errorCode, cause);
            } else {
                log.warn("知识库资料失败状态未写回（已不在 PROCESSING）: docId={}, errorCode={}", docId, errorCode);
            }
        } catch (Exception e) {
            log.error("写回知识库资料失败状态异常: docId={}, errorCode={}", docId, errorCode, e);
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

    private record EmbeddingTarget(AiModelConfig model, AiProviderConfig provider) {
    }

    /** 提交切片时资料已不在 PROCESSING（已删除 / 状态被改），事务回滚即可 */
    private static final class DocStateChangedException extends RuntimeException {
    }
}