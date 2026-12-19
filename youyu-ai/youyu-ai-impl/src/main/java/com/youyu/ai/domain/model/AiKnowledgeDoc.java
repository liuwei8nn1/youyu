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
    private Long createBy;
    private LocalDateTime updateTime;

    private AiKnowledgeDoc() {
    }

    public static AiKnowledgeDoc create(String title, String fileName, String fileId, String fileExt,
                                        long fileSize, String contentHash, LocalDateTime effectiveAt) {
        AiKnowledgeDoc doc = new AiKnowledgeDoc();
        doc.title = title;
        doc.fileName = fileName;
        doc.fileId = fileId;
        doc.fileExt = fileExt;
        doc.fileSize = fileSize;
        doc.contentHash = contentHash;
        doc.status = STATUS_PENDING;
        doc.chunkCount = 0;
        doc.effectiveAt = effectiveAt;
        return doc;
    }

    public static AiKnowledgeDoc restore(Long id, String title, String fileName, String fileId, String fileExt,
                                         long fileSize, String contentHash, String status, int chunkCount,
                                         String errorCode, LocalDateTime effectiveAt, String embeddingModel,
                                         String rawText, String chunkConfigHash, Long createBy,
                                         LocalDateTime updateTime) {
        AiKnowledgeDoc doc = new AiKnowledgeDoc();
        doc.id = id;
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
        doc.createBy = createBy;
        doc.updateTime = updateTime;
        return doc;
    }

    public boolean isSearchable() {
        return STATUS_READY.equals(status);
    }

    /**
     * 已生成过切片的资料，其向量模型与当前启用模型不一致（旧模型，需要重新向量化）。
     * 从未处理成功（embeddingModel 为空）的资料不算 stale，状态列已经表达它未就绪。
     */
    public boolean isStale(String currentEmbeddingModel) {
        if (embeddingModel == null) {
            return false;
        }
        return !embeddingModel.equals(currentEmbeddingModel);
    }
}