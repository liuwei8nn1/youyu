package com.youyu.ai.domain.model;

import lombok.Getter;

/**
 * 知识库切片（领域模型）：正文 + bigram 词元 + 向量字面量。
 * <p>
 * {@code embeddingLiteral} 是 pgvector 文本字面量（如 {@code [0.1,0.2,...]}），
 * 由 {@link #formatVector(float[])} 生成，SQL 侧 CAST 成 vector 绑定。
 */
@Getter
public class AiKnowledgeChunk {

    private Long id;
    private Long docId;
    private int chunkIndex;
    private String title;
    private String sectionPath;
    private String content;
    private String contentBigram;
    private String embeddingLiteral;

    private AiKnowledgeChunk() {
    }

    public static AiKnowledgeChunk draft(Long docId, int chunkIndex, String title, String sectionPath,
                                         String content, String contentBigram) {
        AiKnowledgeChunk chunk = new AiKnowledgeChunk();
        chunk.docId = docId;
        chunk.chunkIndex = chunkIndex;
        chunk.title = title;
        chunk.sectionPath = sectionPath;
        chunk.content = content;
        chunk.contentBigram = contentBigram;
        return chunk;
    }

    public static AiKnowledgeChunk restore(Long id, Long docId, int chunkIndex, String title, String sectionPath,
                                           String content, String contentBigram) {
        AiKnowledgeChunk chunk = draft(docId, chunkIndex, title, sectionPath, content, contentBigram);
        chunk.id = id;
        return chunk;
    }

    /** 回填向量字面量；维度不对直接拒绝，避免把错维度向量送到数据库才报错 */
    public void applyEmbedding(float[] vector) {
        if (vector == null || vector.length != AiModelConfig.EMBEDDING_DIMENSION) {
            throw new IllegalArgumentException("向量维度必须为 " + AiModelConfig.EMBEDDING_DIMENSION);
        }
        this.embeddingLiteral = formatVector(vector);
    }

    public static String formatVector(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}