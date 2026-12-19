package com.youyu.ai.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 知识库检索调试结果（完整通道结果，不做单资料限条数 / 字符预算裁剪）。
 */
@Data
@Schema(description = "知识库检索调试结果")
public class KnowledgeDebugVO {

    private String query;
    private String mode;
    /** 本次实际使用的词项策略：TS_RANK / BM25 */
    private String lexicalStrategy;
    private List<String> queryTokens;
    private String embeddingModel;
    private boolean vectorAvailable;
    private boolean degraded;
    private long elapsedMs;
    private long vectorElapsedMs;
    private long lexicalElapsedMs;
    private List<LexicalHit> lexicalHits;
    private List<VectorHit> vectorHits;
    private List<FusedHit> fused;

    @Data
    @Schema(description = "词项通道命中")
    public static class LexicalHit {
        private Long chunkId;
        private Long docId;
        private String title;
        private String sectionPath;
        private Double rank;
        private Integer chunkIndex;
        private String content;
    }

    @Data
    @Schema(description = "向量通道命中")
    public static class VectorHit {
        private Long chunkId;
        private Long docId;
        private String title;
        private String sectionPath;
        private Double distance;
        private Integer chunkIndex;
        private String content;
    }

    @Data
    @Schema(description = "RRF 融合排序项")
    public static class FusedHit {
        private Long chunkId;
        private Long docId;
        private String title;
        private String sectionPath;
        private Double rrfScore;
        private Integer vectorRank;
        private Integer lexicalRank;
        private Integer chunkIndex;
        private String content;
    }
}