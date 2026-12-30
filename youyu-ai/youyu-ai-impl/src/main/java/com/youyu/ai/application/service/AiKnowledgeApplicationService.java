package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.KnowledgeChunkConfigRequest;
import com.youyu.ai.application.dto.KnowledgeDebugRequest;
import com.youyu.ai.application.dto.KnowledgeReembedRequest;
import com.youyu.ai.application.dto.KnowledgeUploadRequest;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.model.KnowledgeSearchScope;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.knowledge.KnowledgeChunkPolicy;
import com.youyu.ai.domain.service.normalize.DocumentNormalizerRegistry;
import com.youyu.ai.interfaces.converter.KnowledgeVoConverter;
import com.youyu.ai.interfaces.vo.KnowledgeDebugVO;
import com.youyu.ai.interfaces.vo.KnowledgeDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeDocVO;
import com.youyu.ai.interfaces.vo.KnowledgeUploadVO;
import com.youyu.basics.api.file.FileFeignClient;
import com.youyu.basics.api.file.dto.FileMetaVO;
import com.youyu.basics.api.file.dto.FileOwnershipRequest;
import com.youyu.basics.api.meta.model.KnowledgeRetrieveConfig;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.i18n.AssertParam;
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
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 知识库管理应用服务（管理端读写 + 检索调试台薄封装）。
 * <p>
 * 登记同步校验（归属 / 扩展名 / 大小 / 空文件 / 重复）不产生 PENDING 垃圾；
 * 异步处理交给 {@link AiKnowledgeIngestService} + 轮询任务；检索核心复用 {@link KnowledgeRetriever}。
 */
@Slf4j
@Service
public class AiKnowledgeApplicationService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_DEBUG_QUERY_CHARS = 500;
    /** 单文件上传上限（字节，10MB）：与文件服务配置及页面提示保持一致 */
    private static final long MAX_FILE_SIZE_BYTES = 10_485_760L;

    @Resource
    private DocumentNormalizerRegistry normalizerRegistry;

    @Resource
    private AiKnowledgeDocRepository docRepository;

    @Resource
    private AiKnowledgeBaseRepository baseRepository;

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
        Long kbId = request.getKbId();
        baseRepository.findById(kbId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND));
        String fileId = request.getFileId().trim();
        verifyOwnership(fileId, ownerUserId);

        FileMetaVO meta = fetchMeta(fileId);
        String fileName = meta.getFileName();
        if (!StringUtils.hasText(fileName)) {
            throw ClientFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
        }
        String ext = resolveExt(meta);
        List<String> allowed = allowedExtensions();
        AssertParam.assertTrue(allowed.contains(ext), AiI18nKey.AI_KNOWLEDGE_UNSUPPORTED_TYPE,
                String.join(" / ", allowed.stream().map(e -> e.toUpperCase(Locale.ROOT)).toList()));
        AssertParam.assertTrue(meta.getFileSize() == null || meta.getFileSize() <= MAX_FILE_SIZE_BYTES,
                AiI18nKey.AI_KNOWLEDGE_FILE_TOO_LARGE, maxFileSizeMb());

        byte[] content = fetchContent(fileId);
        AssertParam.assertTrue(content.length > 0, AiI18nKey.AI_KNOWLEDGE_FILE_EMPTY);
        AssertParam.assertTrue(content.length <= MAX_FILE_SIZE_BYTES,
                AiI18nKey.AI_KNOWLEDGE_FILE_TOO_LARGE, maxFileSizeMb());

        String contentHash = sha256Hex(content);
        if (docRepository.findByKbIdAndContentHash(kbId, contentHash).isPresent()) {
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_DUPLICATE);
        }

        String txtSeparator = normalizeSeparator(request.getTxtSeparator());
        Integer maxTokens = request.getMaxTokens();
        AssertParam.assertTrue("txt".equals(ext) || (txtSeparator == null && maxTokens == null),
                AiI18nKey.AI_KNOWLEDGE_TXT_OPTIONS_ONLY_TXT);

        // 参数范围与相互关系已在请求校验（KnowledgeUploadRequest#validate）统一拦截，这里只解析落库快照
        KnowledgeChunkParams chunkParams = KnowledgeChunkPolicy.resolve(request.getTargetChars(),
                request.getMaxChars(), request.getOverlapChars(), request.getMinChars(), maxTokens);

        AiKnowledgeDoc doc = AiKnowledgeDoc.create(kbId, request.getTitle().trim(), fileName, fileId, ext,
                content.length, contentHash, request.getEffectiveAt(), txtSeparator, maxTokens, chunkParams);
        Long docId;
        try {
            docId = transactionTemplate.execute(status -> {
                // 与删除知识库共用知识库行锁：锁内重新确认库仍存在，避免保存到已删除知识库产生孤儿资料
                baseRepository.findByIdForUpdate(kbId)
                        .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                                AiI18nKey.AI_KNOWLEDGE_BASE_NOT_FOUND));
                if (docRepository.findByKbIdAndContentHash(kbId, contentHash).isPresent()) {
                    throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_DUPLICATE);
                }
                return docRepository.save(doc);
            });
        } catch (DuplicateKeyException e) {
            // 并发上传同内容：部分唯一索引兜底（23505），转成同一业务错误，不落 500
            throw BusinessFaultException.of(AiI18nKey.AI_KNOWLEDGE_DUPLICATE);
        }
        publishAudit("上传知识库资料", Map.of("docId", docId, "kbId", kbId, "fileExt", ext,
                "fileSize", content.length));
        log.info("知识库资料已登记: docId={}, kbId={}, title={}, ext={}, size={}", docId, kbId, request.getTitle(),
                ext, content.length);
        return new KnowledgeUploadVO(docId, AiKnowledgeDoc.STATUS_PENDING);
    }

    /**
     * 资料列表：kbId 为空返回全部，传了只返回该知识库下的资料；按 update_time DESC。
     */
    public List<KnowledgeDocVO> list(Long kbId) {
        String currentModel = currentEmbeddingModelKey();
        List<AiKnowledgeDoc> docs = kbId == null ? docRepository.findAllSummaries()
                : docRepository.findSummariesByKbIds(List.of(kbId));
        Map<Long, AiKnowledgeBase> bases = baseRepository.listAll().stream()
                .collect(Collectors.toMap(AiKnowledgeBase::getId, Function.identity()));
        return docs.stream().map(doc -> {
            KnowledgeDocVO vo = KnowledgeVoConverter.INSTANCE.toDocVO(doc, currentModel);
            AiKnowledgeBase base = bases.get(doc.getKbId());
            vo.setKbName(base == null ? null : base.getName());
            return vo;
        }).toList();
    }

    /**
     * 资料详情：MD 预览（raw_text 前 2000 字）+ 分页切片（正文前 300 字）。
     */
    public KnowledgeDetailVO detail(Long id, Integer page, Integer size) {
        AiKnowledgeDoc doc = requireDoc(id);
        int actualPage = page == null || page < 1 ? 1 : page;
        int actualSize = size == null || size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        long total = chunkRepository.countByDocId(id);
        int offset = (actualPage - 1) * actualSize;
        List<KnowledgeDetailVO.KnowledgeChunkVO> chunks = offset < total
                ? chunkRepository.findPage(id, offset, actualSize).stream()
                        .map(KnowledgeVoConverter.INSTANCE::toChunkVO)
                        .toList()
                : List.of();

        KnowledgeDetailVO vo = KnowledgeVoConverter.INSTANCE.toDetailVO(doc, currentEmbeddingModelKey());
        if (doc.getKbId() != null) {
            vo.setKbName(baseRepository.findById(doc.getKbId()).map(AiKnowledgeBase::getName).orElse(null));
        }
        vo.setChunkTotal(total);
        vo.setPage(actualPage);
        vo.setSize(actualSize);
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
     * 修改资料切块参数并重新切块：仅 READY / FAILED 可调用；四项参数全量覆盖（请求校验已拦截范围与相互关系）。
     * 落 PENDING 并保留旧指纹，处理链路指纹不一致时用 raw_text 重切（raw_text 为空则回源文件），成功后替换切片。
     */
    public String updateChunkConfig(KnowledgeChunkConfigRequest request) {
        AiKnowledgeDoc doc = requireDoc(request.getId());
        AssertBusiness.assertTrueWithCode(AiKnowledgeDoc.STATUS_READY.equals(doc.getStatus())
                        || AiKnowledgeDoc.STATUS_FAILED.equals(doc.getStatus()),
                GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        KnowledgeChunkParams params = new KnowledgeChunkParams(request.getTargetChars(), request.getMaxChars(),
                request.getOverlapChars(), request.getMinChars());
        int updated = docRepository.markPendingForChunkConfig(doc.getId(), params.targetChars(), params.maxChars(),
                params.overlapChars(), params.minChars(), LocalDateTime.now());
        AssertBusiness.assertTrueWithCode(updated > 0, GenericErrorCode.STATE_NOT_ALLOWED,
                AiI18nKey.AI_KNOWLEDGE_STATE_INVALID);
        publishAudit("修改知识库资料切块参数", Map.of("docId", doc.getId(), "targetChars", params.targetChars(),
                "maxChars", params.maxChars(), "overlapChars", params.overlapChars(),
                "minChars", params.minChars()));
        log.info("知识库资料切块参数已更新并置 PENDING: docId={}, target={}, max={}, overlap={}, min={}",
                doc.getId(), params.targetChars(), params.maxChars(), params.overlapChars(), params.minChars());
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
        Long kbId = request == null ? null : request.getKbId();
        if (requested == null || requested.isEmpty()) {
            List<AiKnowledgeDoc> candidates = kbId == null ? docRepository.findAllSummaries()
                    : docRepository.findSummariesByKbIds(List.of(kbId));
            for (AiKnowledgeDoc doc : candidates) {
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
        int maxTopK = KnowledgeRetrieveConfig.MAX_TOP_K;
        validateTopK(request.getVectorTopK(), maxTopK);
        validateTopK(request.getLexicalTopK(), maxTopK);
        validateTopK(request.getFusionTopK(), maxTopK);
        if (request.getMaxDistance() != null) {
            AssertParam.assertTrue(request.getMaxDistance() >= KnowledgeRetrieveConfig.MIN_DISTANCE
                            && request.getMaxDistance() <= KnowledgeRetrieveConfig.MAX_DISTANCE,
                    AiI18nKey.AI_KNOWLEDGE_MAX_DISTANCE_INVALID);
        }
        String query = request.getQuery().trim();
        AssertParam.assertTrue(query.length() <= MAX_DEBUG_QUERY_CHARS, AiI18nKey.AI_KNOWLEDGE_QUERY_TOO_LONG,
                MAX_DEBUG_QUERY_CHARS);

        KnowledgeSearchScope scope = KnowledgeSearchScope.ofDebug(request.getDocId(), request.getKbId());
        KnowledgeRetriever.SearchOutcome outcome = knowledgeRetriever.search(query, mode,
                request.getVectorTopK(), request.getLexicalTopK(), request.getFusionTopK(),
                request.getMaxDistance(), scope, lexicalStrategy);
        return KnowledgeVoConverter.INSTANCE.toDebugVO(outcome, query, mode.name());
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
            throw ClientFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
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
            throw ClientFaultException.of(AiI18nKey.AI_KNOWLEDGE_FILE_INVALID);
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

    /** 支持的上传扩展名直接取归一化器注册表，不再单独维护配置（新增格式 = 新增 Normalizer Bean） */
    private List<String> allowedExtensions() {
        return normalizerRegistry.supportedExtensions();
    }

    private long maxFileSizeMb() {
        return Math.max(1L, MAX_FILE_SIZE_BYTES / (1024L * 1024L));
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

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("ai")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }
}