package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeIngestProgress;
import com.youyu.ai.domain.model.KnowledgeProcessException;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.knowledge.KnowledgeChunkPolicy;
import com.youyu.ai.domain.service.knowledge.MarkdownChunker;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.domain.service.normalize.NormalizedDocument;
import com.youyu.ai.infrastructure.external.adapter.knowledge.KnowledgeEmbeddingAdapter;
import com.youyu.basics.api.file.FileFeignClient;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 知识库资料处理链路（应用服务）：回源 / 归一化 / 切块 / embedding / 事务替换切片；词项索引在切片 INSERT SQL 里用 pdb.jieba 显式写入。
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
    /** 单篇文档归一化后最大有效字符数，超过判 TOO_LONG（与页面提示的 200000 字符一致） */
    private static final int MAX_DOC_CHARS = 200_000;
    /** embedding 单批切片数（与模型单个请求的批量 / token 上限解耦：超限时适配器按 400/413/422 自动拆半） */
    private static final int EMBEDDING_BATCH_SIZE = 16;

    @Resource
    private AiKnowledgeDocRepository docRepository;

    @Resource
    private AiKnowledgeChunkRepository chunkRepository;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private KnowledgeEmbeddingAdapter embeddingAdapter;

    @Resource
    private DocumentNormalizerRegistry normalizerRegistry;

    @Resource
    private FileFeignClient fileFeignClient;

    @Resource
    private TransactionTemplate transactionTemplate;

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
     * 重做动作按现状确定性分支（不新增模式列，仅 reparse_requested 一个显式标记）：
     * <ul>
     *   <li>reparse_requested=1 或 raw_text 为空：回源文件 → 归一化 → 切块 → embedding；</li>
     *   <li>raw_text 非空且 chunk_config_hash 不一致（或没有切片）：用 raw_text 重切 → embedding；</li>
     *   <li>raw_text 非空、指纹一致且已有切片（reprocess / reembed）：读现有切片正文只重算向量。</li>
     * </ul>
     * 手动停止：页面调 stop 把状态改走，worker 在每批 embedding 前检查状态，在途批次结束后退出、不写切片。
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
            KnowledgeChunkParams chunkParams = doc.getChunkParams();
            String currentConfigHash = KnowledgeChunkPolicy.fingerprint(chunkParams, doc.getTxtSeparator());
            String rawText = doc.getRawText();
            List<AiKnowledgeChunk> chunks;

            boolean forceReparse = doc.isReparseRequested();
            boolean needRechunk = forceReparse
                    || rawText == null
                    || !currentConfigHash.equals(doc.getChunkConfigHash())
                    || chunkRepository.countByDocId(docId) == 0;
            if (needRechunk) {
                if (forceReparse || rawText == null) {
                    byte[] bytes = fetchFileContent(doc);
                    NormalizedDocument normalized = normalizerRegistry.normalize(doc.getFileExt(), bytes,
                            doc.getTitle());
                    if (normalized.charCount() < MIN_EFFECTIVE_CHARS) {
                        throw new KnowledgeProcessException(KnowledgeErrorCode.EMPTY_TEXT,
                                "No effective text extracted: docId=" + docId + ", chars=" + normalized.charCount());
                    }
                    if (normalized.charCount() > MAX_DOC_CHARS) {
                        throw new KnowledgeProcessException(KnowledgeErrorCode.TOO_LONG,
                                "Document too long: docId=" + docId + ", chars=" + normalized.charCount());
                    }
                    rawText = normalized.markdown();
                }
                List<MarkdownChunker.ChunkDraft> drafts = MarkdownChunker.chunk(rawText, chunkConfig(doc),
                        doc.getTxtSeparator());
                if (drafts.isEmpty()) {
                    throw new KnowledgeProcessException(KnowledgeErrorCode.EMPTY_TEXT,
                            "Chunker produced no chunk: docId=" + docId);
                }
                chunks = new ArrayList<>(drafts.size());
                for (int i = 0; i < drafts.size(); i++) {
                    MarkdownChunker.ChunkDraft draft = drafts.get(i);
                    chunks.add(AiKnowledgeChunk.draft(docId, i, doc.getTitle(), draft.sectionPath(), draft.content()));
                }
                log.info("知识库资料已切块: docId={}, chunks={}, fromRawText={}, reparse={}", docId, chunks.size(),
                        doc.getRawText() != null && !forceReparse, forceReparse);
            } else {
                List<AiKnowledgeChunk> existing = chunkRepository.findByDocId(docId);
                chunks = new ArrayList<>(existing.size());
                for (AiKnowledgeChunk old : existing) {
                    chunks.add(AiKnowledgeChunk.draft(docId, old.getChunkIndex(), old.getTitle(),
                            old.getSectionPath(), old.getContent()));
                }
                log.info("知识库资料仅重算向量: docId={}, chunks={}", docId, chunks.size());
            }

            docRepository.updateProgress(docId, 0, chunks.size(), LocalDateTime.now());
            embedChunks(doc, chunks, target, startMs);
            replaceChunksAndMarkReady(docId, chunks, rawText, currentConfigHash,
                    target.model().embeddingModelKey());
            log.info("知识库资料处理完成: docId={}, chunks={}, model={}, costMs={}", docId, chunks.size(),
                    target.model().embeddingModelKey(), System.currentTimeMillis() - startMs);
        } catch (DocStateChangedException e) {
            // 资料已被删除或状态被改：事务已回滚，不覆盖别人的状态
            log.warn("知识库资料处理提交时状态已变更，回滚切片写入: docId={}", docId);
        } catch (KnowledgeProcessException e) {
            if (KnowledgeErrorCode.CANCELLED.equals(e.getErrorCode())) {
                log.info("知识库资料处理已手动停止: docId={}", docId);
                return;
            }
            failDoc(docId, e.getErrorCode(), e);
        } catch (Exception e) {
            log.error("知识库资料处理异常: docId={}", docId, e);
            failDoc(docId, KnowledgeErrorCode.INTERNAL_ERROR, e);
        }
    }

    private MarkdownChunker.ChunkConfig chunkConfig(AiKnowledgeDoc doc) {
        return KnowledgeChunkPolicy.toChunkConfig(doc.getChunkParams());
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
     * 交给适配器批量 embedding + 记账（整篇失败置 EMBED_FAILED，不写任何切片）；
     * 每批开始前校验资料仍为 PROCESSING，每批完成后落库进度（页面展示 + 停止判断的唯一依据）。
     */
    private void embedChunks(AiKnowledgeDoc doc, List<AiKnowledgeChunk> chunks, EmbeddingTarget target,
                             long startMs) {
        Long docId = doc.getId();
        KnowledgeIngestProgress progress = new KnowledgeIngestProgress() {
            @Override
            public boolean beforeBatch(int processedChunks, int totalChunks) {
                return AiKnowledgeDoc.STATUS_PROCESSING.equals(docRepository.findStatus(docId));
            }

            @Override
            public void afterBatch(int processedChunks, int totalChunks) {
                docRepository.updateProgress(docId, processedChunks, totalChunks, LocalDateTime.now());
            }
        };
        embeddingAdapter.embedForIngest(docId, doc.getCreateBy(), chunks, target.model(), target.provider(),
                EMBEDDING_BATCH_SIZE, Math.max(0, target.provider().getMaxRetries()), startMs, progress);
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

    private record EmbeddingTarget(AiModelConfig model, AiProviderConfig provider) {
    }

    /** 提交切片时资料已不在 PROCESSING（已删除 / 状态被改），事务回滚即可 */
    private static final class DocStateChangedException extends RuntimeException {
    }
}