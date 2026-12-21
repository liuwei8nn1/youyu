package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 知识库资料列表视图。
 */
@Data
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
    /** PROCESSING 进度：已向量化切片数 / 总切片数（其余状态为 0 或完成后等于 chunkCount） */
    private Integer processedChunks;
    private Integer totalChunks;
    private Long createBy;
    private LocalDateTime updateTime;
}
