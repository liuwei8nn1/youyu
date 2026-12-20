package com.youyu.ai.interfaces.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 知识库检索调试结果：通道明细与 fused 为完整结果（不做单资料限条数 / 字符预算裁剪），selected 为按配置裁剪后的最终注入片段。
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
    private boolean lexicalAvailable;
    /** 词项通道失败原因码；正常为 null */
    private String lexicalError;
    private boolean vectorAvailable;
    /** 向量通道降级 / 失败原因码；正常为 null */
    private String vectorError;
    private boolean degraded;
    private long elapsedMs;
    private long vectorElapsedMs;
    private long lexicalElapsedMs;
    private List<LexicalHit> lexicalHits;
    private List<VectorHit> vectorHits;
    private List<FusedHit> fused;
    /** 按 maxPerDoc / maxContextChars 裁剪后的最终注入片段（顺序同 fused） */
    private List<FusedHit> selected;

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