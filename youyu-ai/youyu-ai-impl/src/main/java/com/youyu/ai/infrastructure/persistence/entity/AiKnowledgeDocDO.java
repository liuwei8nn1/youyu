package com.youyu.ai.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 知识库资料持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_ai_knowledge_doc")
public class AiKnowledgeDocDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final String KB_ID = "kb_id";
    private Long kbId;
    private String title;
    private String fileName;
    private String fileId;
    private String fileExt;
    private Long fileSize;
    private String contentHash;
    private String status;
    private Integer chunkCount;
    private String errorCode;
    private LocalDateTime effectiveAt;
    private String embeddingModel;
    private String rawText;
    private String chunkConfigHash;
    private Integer reparseRequested;
    private String txtSeparator;
    private Integer maxTokens;
    private Integer targetChars;
    private Integer maxChars;
    private Integer overlapChars;
    private Integer minChars;
    private Integer processedChunks;
    private Integer totalChunks;

    public static final String TITLE = "title";
    public static final String FILE_NAME = "file_name";
    public static final String FILE_ID = "file_id";
    public static final String FILE_EXT = "file_ext";
    public static final String FILE_SIZE = "file_size";
    public static final String CONTENT_HASH = "content_hash";
    public static final String STATUS = "status";
    public static final String CHUNK_COUNT = "chunk_count";
    public static final String ERROR_CODE = "error_code";
    public static final String EFFECTIVE_AT = "effective_at";
    public static final String EMBEDDING_MODEL = "embedding_model";
    public static final String RAW_TEXT = "raw_text";
    public static final String CHUNK_CONFIG_HASH = "chunk_config_hash";
    public static final String REPARSE_REQUESTED = "reparse_requested";
    public static final String TXT_SEPARATOR = "txt_separator";
    public static final String MAX_TOKENS = "max_tokens";
    public static final String TARGET_CHARS = "target_chars";
    public static final String MAX_CHARS = "max_chars";
    public static final String OVERLAP_CHARS = "overlap_chars";
    public static final String MIN_CHARS = "min_chars";
    public static final String PROCESSED_CHUNKS = "processed_chunks";
    public static final String TOTAL_CHUNKS = "total_chunks";
}