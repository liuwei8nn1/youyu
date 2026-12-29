package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.KnowledgeChunkHit;

import java.util.List;

/**
 * 知识库切片仓储端口（切片物理删除，无逻辑删除）。
 */
public interface AiKnowledgeChunkRepository {

    void batchInsert(List<AiKnowledgeChunk> chunks);

    int deleteByDocId(Long docId);

    List<AiKnowledgeChunk> findByDocId(Long docId);

    List<AiKnowledgeChunk> findPage(Long docId, int offset, int limit);

    long countByDocId(Long docId);

    /**
     * 邻块查询：同资料 chunk_index ± 1（阶段 C 工具化复用，阶段一仅提供能力）。
     */
    List<AiKnowledgeChunk> findNeighbors(Long docId, int chunkIndex);

    /**
     * 词项通道：检索 READY 且未删除的资料切片；不按 embedding_model 过滤（模型切换 / 停用不影响词项召回）。
     */
    List<KnowledgeChunkHit> lexicalTsRankSearch(String tsQuery, Long docId, Long kbId, List<Long> allowedKbIds,
                                                int limit);

    /**
     * BM25 词项通道（ParadeDB pg_search + jieba）：检索 READY 且未删除的资料切片；不按 embedding_model 过滤。
     */
    List<KnowledgeChunkHit> lexicalBm25Search(String query, Long docId, Long kbId, List<Long> allowedKbIds,
                                              int limit);

    /**
     * 使用数据库 pdb.jieba 分词器对查询文本分词，返回非空白词元（换行分隔）。
     */
    String tokenizeJieba(String text);

    /**
     * 向量通道：只检索 READY 且 embedding_model 等于当前模型、未删除的资料切片；按余弦距离升序。
     */
    List<KnowledgeChunkHit> vectorSearch(String queryVector, String embeddingModel, double maxDistance,
                                         Long docId, Long kbId, List<Long> allowedKbIds, int limit);
}