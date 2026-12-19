package com.youyu.ai.domain.model;

import lombok.Data;

/**
 * 检索通道命中项（词项 / 向量两路 SQL 的投影）。
 * <p>
 * 词项通道 {@code score = ts_rank_cd}（越大越好）；向量通道 {@code score = 余弦距离}（越小越好）。
 */
@Data
public class KnowledgeChunkHit {

    private Long chunkId;
    private Long docId;
    private Integer chunkIndex;
    private String title;
    private String sectionPath;
    private String content;
    private Double score;
}