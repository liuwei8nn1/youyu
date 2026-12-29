package com.youyu.ai.domain.model;

import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 知识库资料（领域模型），事实源 {@code yy_ai_knowledge_doc}。
 * <p>
 * 状态机：PENDING → PROCESSING → READY / FAILED；READY / FAILED 可重新处理回 PENDING；
 * 重处理期间保留旧切片与 {@code chunkCount}，成功时事务替换，失败按 {@code chunkCount > 0} 恢复 READY 或置 FAILED。
 */
@Getter
public class AiKnowledgeDoc {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_READY = "READY";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;
    /** 所属知识库 ID */
    private Long kbId;
    private String title;
    private String fileName;
    private String fileId;
    private String fileExt;
    private long fileSize;
    private String contentHash;
    private String status;
    private int chunkCount;
    private String errorCode;
    private LocalDateTime effectiveAt;
    private String embeddingModel;
    private String rawText;
    private String chunkConfigHash;
    /** TXT 文档级自定义分隔符（按它强制切块边界），可空 */
    private String txtSeparator;
    /** TXT 文档级最大 token 上限（按 chars-per-token 估算换算成字符上限），可空 */
    private Integer maxTokens;
    /** 本篇文档级切块参数（上传时按请求与默认值解析成有效值并保存，不随全局配置变化） */
    private KnowledgeChunkParams chunkParams;
    /** 本次处理进度：已向量化切片数 / 总切片数（只用于 PROCESSING 展示） */
    private int processedChunks;
    private int totalChunks;
    /** 下次处理是否强制回源文件重新解析（重解析按钮置位，成功 / 失败 / 手动停止后清零） */
    private boolean reparseRequested;
    private Long createBy;
    private LocalDateTime updateTime;

    private AiKnowledgeDoc() {
    }

    public static AiKnowledgeDoc create(Long kbId, String title, String fileName, String fileId, String fileExt,
                                        long fileSize, String contentHash, LocalDateTime effectiveAt,
                                        String txtSeparator, Integer maxTokens, KnowledgeChunkParams chunkParams) {
        AiKnowledgeDoc doc = new AiKnowledgeDoc();
        doc.kbId = kbId;
        doc.title = title;
        doc.fileName = fileName;
        doc.fileId = fileId;
        doc.fileExt = fileExt;
        doc.fileSize = fileSize;
        doc.contentHash = contentHash;
        doc.status = STATUS_PENDING;
        doc.chunkCount = 0;
        doc.effectiveAt = effectiveAt;
        doc.txtSeparator = txtSeparator;
        doc.maxTokens = maxTokens;
        doc.chunkParams = chunkParams;
        return doc;
    }

    public static AiKnowledgeDoc restore(Long id, Long kbId, String title, String fileName, String fileId,
                                         String fileExt, long fileSize, String contentHash, String status,
                                         int chunkCount, String errorCode, LocalDateTime effectiveAt,
                                         String embeddingModel, String rawText, String chunkConfigHash,
                                         boolean reparseRequested, String txtSeparator, Integer maxTokens,
                                         KnowledgeChunkParams chunkParams, int processedChunks, int totalChunks,
                                         Long createBy, LocalDateTime updateTime) {
        AiKnowledgeDoc doc = new AiKnowledgeDoc();
        doc.id = id;
        doc.kbId = kbId;
        doc.title = title;
        doc.fileName = fileName;
        doc.fileId = fileId;
        doc.fileExt = fileExt;
        doc.fileSize = fileSize;
        doc.contentHash = contentHash;
        doc.status = status;
        doc.chunkCount = chunkCount;
        doc.errorCode = errorCode;
        doc.effectiveAt = effectiveAt;
        doc.embeddingModel = embeddingModel;
        doc.rawText = rawText;
        doc.chunkConfigHash = chunkConfigHash;
        doc.reparseRequested = reparseRequested;
        doc.txtSeparator = txtSeparator;
        doc.maxTokens = maxTokens;
        doc.chunkParams = chunkParams;
        doc.processedChunks = processedChunks;
        doc.totalChunks = totalChunks;
        doc.createBy = createBy;
        doc.updateTime = updateTime;
        return doc;
    }

    public boolean isSearchable() {
        return STATUS_READY.equals(status);
    }

    /**
     * 已生成过切片的资料，其向量模型与当前启用模型不一致（旧模型，需要重新向量化）。
     * 从未处理成功（embeddingModel 为空）或当前未启用向量模型（currentEmbeddingModel 为空）都不算 stale：
     * 前者由状态列表达未就绪，后者是模型被停用而非切换。
     */
    public boolean isStale(String currentEmbeddingModel) {
        if (embeddingModel == null || currentEmbeddingModel == null) {
            return false;
        }
        return !embeddingModel.equals(currentEmbeddingModel);
    }
}