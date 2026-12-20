package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.config.KnowledgeProperties;
import com.youyu.ai.application.dto.KnowledgeDebugRequest;
import com.youyu.ai.application.dto.KnowledgeReembedRequest;
import com.youyu.ai.application.dto.KnowledgeUploadRequest;
import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.interfaces.vo.KnowledgeDebugVO;
import com.youyu.ai.interfaces.vo.KnowledgeDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeDocVO;
import com.youyu.ai.interfaces.vo.KnowledgeUploadVO;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 知识库管理应用服务（管理端读写 + 检索调试台薄封装）。
 * <p>
 * 登记同步校验（归属 / 扩展名 / 大小 / 空文件 / 重复）不产生 PENDING 垃圾；
 * 异步处理交给 {@link AiKnowledgeIngestService} + 轮询任务；检索核心复用 {@link KnowledgeRetriever}。
 */
@Slf4j
@Service
public class AiKnowledgeApplicationService {

    private static final int RAW_TEXT_PREVIEW_CHARS = 2000;
    private static final int CHUNK_PREVIEW_CHARS = 300;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_DEBUG_QUERY_CHARS = 500;

    @Resource
    private KnowledgeProperties properties;

    @Resource
    private AiKnowledgeDocRepository docRepository;

    @Resource
    private AiKnowledgeChunkRepository chunkRepository;

    @Resource
    private ModelCatalog modelCatalog;

    @Resource
    private FileFeignClient fileFeignClient;

    @Resource
    private KnowledgeRetriever knowledgeRetriever;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private OperLogPublisher operLogPublisher;

    // ==================== 管理端接口 ====================

    /**
     * 上传登记：校验文件归属 / 类型 / 大小 / 去重后落 PENDING，等待异步处理。
     */
    public KnowledgeUploadVO upload(KnowledgeUploadRequest request) {
        Long ownerUserId = UserContextHolder.getUserId();
        String fileId = request.getFileId().trim();
        verifyOwnership(fileId, ownerUserId);

        FileMetaVO meta = fetchMeta(fileId);
        String fileName = meta.getFileName();
        if (!StringUtils.hasText(fileName)) {
            throw BusinessFaultException.withKey(GenericErrorCode.PARAM_INVALID, AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
        }
        String ext = resolveExt(meta);
        List<String> allowed = allowedExtensions();
        AssertParam.assertTrue(allowed.contains(ext), AiI18nKey.AI_KNOWLEDGE_UNSUPPORTED_TYPE,
                String.join(" / ", allowed.stream().map(e -> e.toUpperCase(Locale.ROOT)).toList()));
        AssertParam.assertTrue(meta.getFileSize() == null || meta.getFileSize() <= properties.getMaxFileSize(),
                AiI18nKey.AI_KNOWLEDGE_FILE_TOO_LARGE, maxFileSizeMb());

        byte[] content = fetchContent(fileId);
        AssertParam.assertTrue(content.length > 0, AiI18nKey.AI_KNOWLEDGE_FILE_EMPTY);
        AssertParam.assertTrue(content.length <= properties.getMaxFileSize(),
                AiI18nKey.AI_KNOWLEDGE_FILE_TOO_LARGE, maxFileSizeMb());

        String contentHash = sha256Hex(content);
        if (docRepository.findByContentHash(contentHash).isPresent()) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_DUPLICATE);
        }

        String txtSeparator = normalizeSeparator(request.getTxtSeparator());
        Integer maxTokens = request.getMaxTokens();
        AssertParam.assertTrue("txt".equals(ext) || (txtSeparator == null && maxTokens == null),
                AiI18nKey.AI_KNOWLEDGE_TXT_OPTIONS_ONLY_TXT);

        AiKnowledgeDoc doc = AiKnowledgeDoc.create(request.getTitle().trim(), fileName, fileId, ext,
                content.length, contentHash, request.getEffectiveAt(), txtSeparator, maxTokens);
        Long docId;
        try {
            docId = docRepository.save(doc);
        } catch (DuplicateKeyException e) {
            // 并发上传同内容：部分唯一索引兜底（23505），转成同一业务错误，不落 500
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_DUPLICATE);
        }
        publishAudit("上传知识库资料", Map.of("docId", docId, "fileExt", ext, "fileSize", content.length));
        log.info("知识库资料已登记: docId={}, title={}, ext={}, size={}", docId, request.getTitle(), ext,
                content.length);
        return new KnowledgeUploadVO(docId, AiKnowledgeDoc.STATUS_PENDING);
    }

    /**
     * 全部未删除资料，按 update_time DESC。
     */
    public List<KnowledgeDocVO> list() {
        String currentModel = currentEmbeddingModelKey();
        return docRepository.findAllSummaries().stream()
                .map(doc -> KnowledgeDocVO.of(doc, currentModel))
                .toList();
    }

    /**
     * 资料详情：MD 预览（raw_text 前 2000 字）+ 分页切片（正文前 300 字）。
     */
    public KnowledgeDetailVO detail(Long id, Integer page, Integer size) {
        AiKnowledgeDoc doc = requireDoc(id);
        String currentModel = currentEmbeddingModelKey();
        int actualPage = page == null || page < 1 ? 1 : page;
        int actualSize = size == null || size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        KnowledgeDetailVO vo = new KnowledgeDetailVO();
        vo.setId(doc.getId());
        vo.setTitle(doc.getTitle());
        vo.setFileName(doc.getFileName());
        vo.setFileExt(doc.getFileExt());
        vo.setFileSize(doc.getFileSize());
        vo.setStatus(doc.getStatus());
        vo.setChunkCount(doc.getChunkCount());
        vo.setErrorCode(doc.getErrorCode());
        String errorKey = KnowledgeErrorCode.messageKey(doc.getErrorCode());
        vo.setErrorMessage(errorKey == null ? null : I18N.msg(errorKey));
        vo.setEffectiveAt(doc.getEffectiveAt());
        vo.setEmbeddingModel(doc.getEmbeddingModel());
        boolean stale = doc.isStale(currentModel);
        vo.setStale(stale);
        vo.setSearchable(doc.isSearchable() && currentModel != null && currentModel.equals(doc.getEmbeddingModel()));
        vo.setTxtSeparator(doc.getTxtSeparator());
        vo.setMaxTokens(doc.getMaxTokens());
        vo.setProcessedChunks(doc.getProcessedChunks());
        vo.setTotalChunks(doc.getTotalChunks());
        vo.setRawTextPreview(truncate(doc.getRawText(), RAW_TEXT_PREVIEW_CHARS));
        long total = chunkRepository.countByDocId(id);
        vo.setChunkTotal(total);
        vo.setPage(actualPage);
        vo.setSize(actualSize);
        int offset = (actualPage - 1) * actualSize;
        List<KnowledgeDetailVO.KnowledgeChunkVO> chunks = new ArrayList<>();
        if (offset < total) {
            for (AiKnowledgeChunk chunk : chunkRepository.findPage(id, offset, actualSize)) {
                KnowledgeDetailVO.KnowledgeChunkVO cvo = new KnowledgeDetailVO.KnowledgeChunkVO();
                cvo.setChunkId(chunk.getId());
                cvo.setChunkIndex(chunk.getChunkIndex());
                cvo.setSectionPath(chunk.getSectionPath());
                cvo.setContent(truncate(chunk.getContent(), CHUNK_PREVIEW_CHARS));
                chunks.add(cvo);
            }
        }
        vo.setChunks(chunks);
        return vo;
    }

    /**
     * 重新处理：仅 READY / FAILED 可调用；CAS 置 PENDING，由轮询任务按现状分支决定重解析 / 重切 / 只重算向量。
     */
    public String reprocess(Long id) {
        AiKnowledgeDoc doc = requireDoc(id);
        AssertBusiness.assertTrueWithCode(AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus())
                        || AiKnowledgeDoc.STATUS_FAILED.equals(doc.getStatus()),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        int updated = docRepository.markPending(id, LocalDateTime.now());
        AssertBusiness.assertTrueWithCode(updated > 0, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        publishAudit("重新处理知识库资料", Map.of("docId", id));
        log.info("知识库资料已置 PENDING 等待重新处理: docId={}", id);
        return AiKnowledgeDoc.STATUS_PENDING;
    }

    /**
     * 重解析：仅 READY / FAILED 可调用；CAS 置 PENDING + reparse_requested=1，强制回源文件重新解析、切块、向量化。
     * 失败时旧 raw_text 与旧切片保持不动（恢复 READY/FAILED），不会丢掉当前可用版本。
     */
    public String reparse(Long id) {
        AiKnowledgeDoc doc = requireDoc(id);
        AssertBusiness.assertTrueWithCode(AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus())
                        || AiKnowledgeDoc.STATUS_FAILED.equals(doc.getStatus()),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        int updated = docRepository.markPendingForReparse(id, LocalDateTime.now());
        AssertBusiness.assertTrueWithCode(updated > 0, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        publishAudit("重解析知识库资料", Map.of("docId", id));
        log.info("知识库资料已置 PENDING 等待重解析: docId={}", id);
        return AiKnowledgeDoc.STATUS_PENDING;
    }

    /**
     * 手动停止处理中的资料：PROCESSING → chunk_count>0 ? READY（保留旧切片，不记失败码）: FAILED(CANCELLED)；
     * worker 在下一批 embedding 前发现状态变化即中止，不写切片。
     */
    public String stop(Long id) {
        AiKnowledgeDoc doc = requireDoc(id);
        AssertBusiness.assertTrueWithCode(AiKnowledgeDoc.STATUS_PROCESSING.equals(doc.getStatus()),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        int updated = docRepository.markStopped(id, LocalDateTime.now());
        AssertBusiness.assertTrueWithCode(updated > 0, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        publishAudit("停止知识库资料处理", Map.of("docId", id));
        String status = doc.getChunkCount() > 0 ? AiKnowledgeDoc.STATUS_READY : AiKnowledgeDoc.STATUS_FAILED;
        log.info("知识库资料处理已手动停止: docId={}, restoredStatus={}", id, status);
        return status;
    }

    /**
     * 重新向量化：空 docIds = 全部 stale 资料；只重算向量、不重切（处理链路按 chunk_config_hash 判定）。
     *
     * @return 实际置为 PENDING 的资料数
     */
    public int reembed(KnowledgeReembedRequest request) {
        String currentModel = currentEmbeddingModelKey();
        AssertBusiness.assertNotNull(currentModel, AiI18nKey.AI_KNOWLEDGE_ERROR_EMBED_NOT_CONFIGURED);

        List<Long> targetIds = new ArrayList<>();
        List<Long> requested = request == null ? null : request.getDocIds();
        if (requested == null || requested.isEmpty()) {
            for (AiKnowledgeDoc doc : docRepository.findAllSummaries()) {
                if (isReembedEligible(doc) && doc.isStale(currentModel)) {
                    targetIds.add(doc.getId());
                }
            }
        } else {
            for (Long docId : requested) {
                AiKnowledgeDoc doc = requireDoc(docId);
                if (isReembedEligible(doc)) {
                    targetIds.add(docId);
                }
            }
        }
        if (targetIds.isEmpty()) {
            return 0;
        }
        int queued = docRepository.markPendingBatch(targetIds, LocalDateTime.now());
        publishAudit("重新向量化知识库资料", Map.of("queued", queued));
        log.info("知识库资料已置 PENDING 等待重新向量化: count={}", queued);
        return queued;
    }

    /**
     * 删除资料：同事务逻辑删 doc + 物理删该 doc 全部切片（含向量列）；不删文件服务源文件。
     */
    public void delete(Long id) {
        AiKnowledgeDoc doc = requireDoc(id);
        transactionTemplate.executeWithoutResult(status -> {
            chunkRepository.deleteByDocId(id);
            boolean removed = docRepository.removeById(id);
            if (!removed) {
                throw BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND);
            }
        });
        publishAudit("删除知识库资料", Map.of("docId", id));
        log.info("知识库资料已删除: docId={}, title={}", id, doc.getTitle());
    }

    /**
     * 检索调试台：薄封装 {@link KnowledgeRetriever#search}，参数按配置上限校验，返回完整通道明细。
     */
    public KnowledgeDebugVO debug(KnowledgeDebugRequest request) {
        KnowledgeRetriever.SearchMode mode = KnowledgeRetriever.SearchMode.of(request.getMode());
        AssertParam.assertTrue(mode != null, AiI18nKey.AI_KNOWLEDGE_MODE_INVALID);
        KnowledgeLexicalStrategy lexicalStrategy = null;
        if (StringUtils.hasText(request.getLexicalStrategy())) {
            lexicalStrategy = KnowledgeLexicalStrategy.of(request.getLexicalStrategy());
            AssertParam.assertTrue(lexicalStrategy != null, AiI18nKey.AI_KNOWLEDGE_LEXICAL_STRATEGY_INVALID);
        }
        int maxTopK = Math.max(1, properties.getDebug().getMaxTopK());
        validateTopK(request.getVectorTopK(), maxTopK);
        validateTopK(request.getLexicalTopK(), maxTopK);
        validateTopK(request.getFusionTopK(), maxTopK);
        if (request.getMaxDistance() != null) {
            AssertParam.assertTrue(request.getMaxDistance() >= 0 && request.getMaxDistance() <= 2,
                    AiI18nKey.AI_KNOWLEDGE_MAX_DISTANCE_INVALID);
        }
        String query = request.getQuery().trim();
        AssertParam.assertTrue(query.length() <= MAX_DEBUG_QUERY_CHARS, AiI18nKey.AI_KNOWLEDGE_QUERY_TOO_LONG,
                MAX_DEBUG_QUERY_CHARS);

        KnowledgeRetriever.SearchOutcome outcome = knowledgeRetriever.search(query, mode,
                request.getVectorTopK(), request.getLexicalTopK(), request.getFusionTopK(),
                request.getMaxDistance(), request.getDocId(), lexicalStrategy);

        KnowledgeDebugVO vo = new KnowledgeDebugVO();
        vo.setQuery(query);
        vo.setMode(mode.name());
        vo.setLexicalStrategy(outcome.getLexicalStrategy().name());
        vo.setQueryTokens(outcome.getQueryTokens());
        vo.setEmbeddingModel(outcome.getEmbeddingModel());
        vo.setLexicalAvailable(outcome.isLexicalAvailable());
        vo.setLexicalError(outcome.getLexicalError());
        vo.setVectorAvailable(outcome.isVectorAvailable());
        vo.setVectorError(outcome.getVectorError());
        vo.setDegraded(outcome.isDegraded());
        vo.setElapsedMs(outcome.getElapsedMs());
        vo.setVectorElapsedMs(outcome.getVectorElapsedMs());
        vo.setLexicalElapsedMs(outcome.getLexicalElapsedMs());
        vo.setLexicalHits(outcome.getLexicalHits().stream().map(AiKnowledgeApplicationService::toLexicalHit).toList());
        vo.setVectorHits(outcome.getVectorHits().stream().map(AiKnowledgeApplicationService::toVectorHit).toList());
        vo.setFused(outcome.getFused().stream().map(AiKnowledgeApplicationService::toFusedHit).toList());
        vo.setSelected(outcome.getSelected().stream().map(AiKnowledgeApplicationService::toFusedHit).toList());
        return vo;
    }

    // ==================== 内部 ====================

    private void verifyOwnership(String fileId, Long ownerUserId) {
        FileOwnershipRequest ownership = new FileOwnershipRequest();
        ownership.setFileIds(List.of(fileId));
        ownership.setOwnerUserId(ownerUserId);
        Result<List<String>> owned;
        try {
            owned = fileFeignClient.owned(ownership);
        } catch (RuntimeException e) {
            log.warn("校验知识库文件归属失败: fileId={}", fileId, e);
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED);
        }
        if (owned == null || !owned.isSuccess() || owned.getData() == null
                || !owned.getData().contains(fileId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.PARAM_INVALID, AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
        }
    }

    private FileMetaVO fetchMeta(String fileId) {
        Result<FileMetaVO> result;
        try {
            result = fileFeignClient.meta(fileId);
        } catch (RuntimeException e) {
            log.warn("读取知识库文件元信息失败: fileId={}", fileId, e);
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED);
        }
        if (result == null || !result.isSuccess() || result.getData() == null) {
            throw BusinessFaultException.withKey(GenericErrorCode.PARAM_INVALID, AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
        }
        return result.getData();
    }

    private byte[] fetchContent(String fileId) {
        try {
            byte[] bytes = fileFeignClient.content(fileId);
            return bytes == null ? new byte[0] : bytes;
        } catch (RuntimeException e) {
            log.warn("读取知识库文件内容失败: fileId={}", fileId, e);
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_READ_FAILED);
        }
    }

    /** 自定义分隔符：去首尾空白，支持 \\n / \\t / \\r 转义；空白返回 null */
    private static String normalizeSeparator(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String value = raw.trim()
                .replace("\\n", "\n")
                .replace("\\t", "\t")
                .replace("\\r", "\r");
        return value.isBlank() ? null : value;
    }

    private static String resolveExt(FileMetaVO meta) {
        String ext = meta.getExt();
        if (!StringUtils.hasText(ext) && meta.getFileName() != null) {
            int dot = meta.getFileName().lastIndexOf('.');
            if (dot >= 0 && dot < meta.getFileName().length() - 1) {
                ext = meta.getFileName().substring(dot + 1);
            }
        }
        return ext == null ? "" : ext.trim().toLowerCase(Locale.ROOT);
    }

    private List<String> allowedExtensions() {
        List<String> allowed = properties.getAllowedExtensions();
        if (allowed == null || allowed.isEmpty()) {
            return List.of();
        }
        return allowed.stream().map(e -> e.trim().toLowerCase(Locale.ROOT)).toList();
    }

    private long maxFileSizeMb() {
        return Math.max(1L, properties.getMaxFileSize() / (1024L * 1024L));
    }

    private String currentEmbeddingModelKey() {
        return modelCatalog.findEnabledEmbedding().map(AiModelConfig::embeddingModelKey).orElse(null);
    }

    private static boolean isReembedEligible(AiKnowledgeDoc doc) {
        return (AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus())
                || AiKnowledgeDoc.STATUS_FAILED.equals(doc.getStatus()))
                && doc.getChunkCount() > 0;
    }

    private AiKnowledgeDoc requireDoc(Long id) {
        return docRepository.findById(id)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_KNOWLEDGE_DOC_NOT_FOUND));
    }

    private void validateTopK(Integer value, int maxTopK) {
        AssertParam.assertTrue(value == null || (value >= 1 && value <= maxTopK),
                AiI18nKey.AI_KNOWLEDGE_TOP_K_INVALID, 1, maxTopK);
    }

    private static String truncate(String text, int maxChars) {
        if (text == null) {
            return null;
        }
        if (text.length() <= maxChars) {
            return text;
        }
        int end = text.offsetByCodePoints(0, Math.min(maxChars, text.codePointCount(0, text.length())));
        return text.substring(0, end);
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static KnowledgeDebugVO.LexicalHit toLexicalHit(KnowledgeChunkHit hit) {
        KnowledgeDebugVO.LexicalHit vo = new KnowledgeDebugVO.LexicalHit();
        vo.setChunkId(hit.getChunkId());
        vo.setDocId(hit.getDocId());
        vo.setTitle(hit.getTitle());
        vo.setSectionPath(hit.getSectionPath());
        vo.setRank(hit.getScore());
        vo.setChunkIndex(hit.getChunkIndex());
        vo.setContent(hit.getContent());
        return vo;
    }

    private static KnowledgeDebugVO.VectorHit toVectorHit(KnowledgeChunkHit hit) {
        KnowledgeDebugVO.VectorHit vo = new KnowledgeDebugVO.VectorHit();
        vo.setChunkId(hit.getChunkId());
        vo.setDocId(hit.getDocId());
        vo.setTitle(hit.getTitle());
        vo.setSectionPath(hit.getSectionPath());
        vo.setDistance(hit.getScore());
        vo.setChunkIndex(hit.getChunkIndex());
        vo.setContent(hit.getContent());
        return vo;
    }

    private static KnowledgeDebugVO.FusedHit toFusedHit(KnowledgeRetriever.FusedHit hit) {
        KnowledgeDebugVO.FusedHit vo = new KnowledgeDebugVO.FusedHit();
        vo.setChunkId(hit.chunkId());
        vo.setDocId(hit.docId());
        vo.setTitle(hit.title());
        vo.setSectionPath(hit.sectionPath());
        vo.setRrfScore(hit.rrfScore());
        vo.setVectorRank(hit.vectorRank());
        vo.setLexicalRank(hit.lexicalRank());
        vo.setChunkIndex(hit.chunkIndex());
        vo.setContent(hit.content());
        return vo;
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("ai")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}