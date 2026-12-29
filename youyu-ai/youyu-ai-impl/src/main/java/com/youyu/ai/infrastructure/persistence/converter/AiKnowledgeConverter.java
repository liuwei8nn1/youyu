package com.youyu.ai.infrastructure.persistence.converter;

import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeChunkDO;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocDO;

/**
 * 知识库 领域模型 ↔ 持久化对象 转换（手写，涉及空值兜底与派生字段）。
 */
public final class AiKnowledgeConverter {

    private AiKnowledgeConverter() {
    }

    public static AiKnowledgeDoc toDoc(AiKnowledgeDocDO entity) {
        if (entity == null) {
            return null;
        }
        return AiKnowledgeDoc.restore(entity.getId(), entity.getKbId(), entity.getTitle(), entity.getFileName(),
                entity.getFileId(), entity.getFileExt(), entity.getFileSize() == null ? 0L : entity.getFileSize(),
                entity.getContentHash(), entity.getStatus(),
                entity.getChunkCount() == null ? 0 : entity.getChunkCount(),
                entity.getErrorCode(), entity.getEffectiveAt(), entity.getEmbeddingModel(),
                entity.getRawText(), entity.getChunkConfigHash(),
                entity.getReparseRequested() != null && entity.getReparseRequested() == 1,
                entity.getTxtSeparator(), entity.getMaxTokens(),
                new KnowledgeChunkParams(entity.getTargetChars(), entity.getMaxChars(),
                        entity.getOverlapChars(), entity.getMinChars()),
                entity.getProcessedChunks() == null ? 0 : entity.getProcessedChunks(),
                entity.getTotalChunks() == null ? 0 : entity.getTotalChunks(),
                entity.getCreateBy(), entity.getUpdateTime());
    }

    public static AiKnowledgeDocDO toDocDO(AiKnowledgeDoc doc) {
        AiKnowledgeDocDO entity = new AiKnowledgeDocDO();
        entity.setKbId(doc.getKbId());
        entity.setTitle(doc.getTitle());
        entity.setFileName(doc.getFileName());
        entity.setFileId(doc.getFileId());
        entity.setFileExt(doc.getFileExt());
        entity.setFileSize(doc.getFileSize());
        entity.setContentHash(doc.getContentHash());
        entity.setStatus(doc.getStatus());
        entity.setChunkCount(doc.getChunkCount());
        entity.setErrorCode(doc.getErrorCode());
        entity.setEffectiveAt(doc.getEffectiveAt());
        entity.setEmbeddingModel(doc.getEmbeddingModel());
        entity.setRawText(doc.getRawText());
        entity.setChunkConfigHash(doc.getChunkConfigHash());
        entity.setReparseRequested(doc.isReparseRequested() ? 1 : 0);
        entity.setTxtSeparator(doc.getTxtSeparator());
        entity.setMaxTokens(doc.getMaxTokens());
        entity.setTargetChars(doc.getChunkParams().targetChars());
        entity.setMaxChars(doc.getChunkParams().maxChars());
        entity.setOverlapChars(doc.getChunkParams().overlapChars());
        entity.setMinChars(doc.getChunkParams().minChars());
        entity.setProcessedChunks(doc.getProcessedChunks());
        entity.setTotalChunks(doc.getTotalChunks());
        return entity;
    }

    public static AiKnowledgeChunk toChunk(AiKnowledgeChunkDO entity) {
        if (entity == null) {
            return null;
        }
        return AiKnowledgeChunk.restore(entity.getId(), entity.getDocId(),
                entity.getChunkIndex() == null ? 0 : entity.getChunkIndex(),
                entity.getTitle(), entity.getSectionPath(), entity.getContent());
    }

    public static AiKnowledgeChunkDO toChunkDO(AiKnowledgeChunk chunk) {
        AiKnowledgeChunkDO entity = new AiKnowledgeChunkDO();
        entity.setId(chunk.getId());
        entity.setDocId(chunk.getDocId());
        entity.setChunkIndex(chunk.getChunkIndex());
        entity.setTitle(chunk.getTitle());
        entity.setSectionPath(chunk.getSectionPath());
        entity.setContent(chunk.getContent());
        entity.setEmbeddingLiteral(chunk.getEmbeddingLiteral());
        return entity;
    }
}