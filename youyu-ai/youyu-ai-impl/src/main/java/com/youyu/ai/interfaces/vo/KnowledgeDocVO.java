package com.youyu.ai.interfaces.vo;

import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeErrorCode;
import com.youyu.common.i18n.I18N;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识库资料列表视图。
 */
@Data
@Schema(description = "知识库资料列表项")
public class KnowledgeDocVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    private String title;
    private String fileName;
    private String fileExt;
    private Long fileSize;
    private String status;
    private Integer chunkCount;
    private String errorCode;
    /** 后端按当前 Locale 渲染的失败原因；errorCode 为空时为 null */
    private String errorMessage;
    private LocalDateTime effectiveAt;
    private String embeddingModel;
    /** 是否与当前启用的 EMBEDDING 模型不一致（需要重新向量化） */
    private Boolean stale;
    private Long createBy;
    private LocalDateTime updateTime;

    public static KnowledgeDocVO of(AiKnowledgeDoc doc, String currentEmbeddingModel) {
        KnowledgeDocVO vo = new KnowledgeDocVO();
        vo.setId(doc.getId());
        vo.setTitle(doc.getTitle());
        vo.setFileName(doc.getFileName());
        vo.setFileExt(doc.getFileExt());
        vo.setFileSize(doc.getFileSize());
        vo.setStatus(doc.getStatus());
        vo.setChunkCount(doc.getChunkCount());
        vo.setErrorCode(doc.getErrorCode());
        String key = KnowledgeErrorCode.messageKey(doc.getErrorCode());
        vo.setErrorMessage(key == null ? null : I18N.msg(key));
        vo.setEffectiveAt(doc.getEffectiveAt());
        vo.setEmbeddingModel(doc.getEmbeddingModel());
        vo.setStale(doc.isStale(currentEmbeddingModel));
        vo.setCreateBy(doc.getCreateBy());
        vo.setUpdateTime(doc.getUpdateTime());
        return vo;
    }
}