package com.youyu.ai.interfaces.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 知识库资料详情视图：资料信息 + 归一化 Markdown 预览 + 分页切片。
 */
@Data
public class KnowledgeDetailVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;
    /** 所属知识库 ID / 名称 */
    private Long kbId;
    private String kbName;
    private String title;
    private String fileName;
    private String fileExt;
    private Long fileSize;
    private String status;
    private Integer chunkCount;
    private String errorCode;
    private String errorMessage;
    private LocalDateTime effectiveAt;
    private String embeddingModel;
    /** 资料原文内容 SHA-256 */
    private String contentHash;
    private Boolean stale;
    /** 当前是否参与检索：READY 且 embedding_model 等于当前启用向量模型 */
    private Boolean searchable;
    /** TXT 文档级自定义分隔符（可空） */
    private String txtSeparator;
    /** TXT 文档级最大 token（可空） */
    private Integer maxTokens;
    /** 本篇文档级切块参数（上传时解析保存的有效值） */
    private Integer targetChars;
    private Integer maxChars;
    private Integer overlapChars;
    private Integer minChars;
    /** PROCESSING 进度：已向量化切片数 / 总切片数 */
    private Integer processedChunks;
    private Integer totalChunks;
    /** 归一化后 Markdown 全文前 2000 字 */
    private String rawTextPreview;
    private Long chunkTotal;
    private Integer page;
    private Integer size;
    private List<KnowledgeChunkVO> chunks;

    @Data
    public static class KnowledgeChunkVO implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
        private Long chunkId;
        private Integer chunkIndex;
        private String sectionPath;
        /** 切片正文前 300 字 */
        private String content;
    }
}