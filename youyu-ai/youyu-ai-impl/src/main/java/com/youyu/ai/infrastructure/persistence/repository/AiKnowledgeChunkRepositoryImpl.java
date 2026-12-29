package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiKnowledgeChunk;
import com.youyu.ai.domain.model.KnowledgeChunkHit;
import com.youyu.ai.domain.repository.AiKnowledgeChunkRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiKnowledgeConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeChunkDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiKnowledgeChunkMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库切片仓储实现。
 */
@Repository
public class AiKnowledgeChunkRepositoryImpl
        extends BaseRepositoryImpl<AiKnowledgeChunkDO, AiKnowledgeChunkMapper, Long>
        implements AiKnowledgeChunkRepository {

    /** 单条 INSERT 的切片行数：每行带 1024 维向量字面量，太大单 SQL 会占满内存与协议包 */
    private static final int INSERT_BATCH_SIZE = 50;

    @Override
    public void batchInsert(List<AiKnowledgeChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        for (int from = 0; from < chunks.size(); from += INSERT_BATCH_SIZE) {
            int to = Math.min(from + INSERT_BATCH_SIZE, chunks.size());
            List<AiKnowledgeChunkDO> batch = new ArrayList<>(to - from);
            for (AiKnowledgeChunk chunk : chunks.subList(from, to)) {
                batch.add(AiKnowledgeConverter.toChunkDO(chunk));
            }
            baseDao.batchInsert(batch);
        }
    }

    @Override
    public int deleteByDocId(Long docId) {
        return baseDao.deleteByDocId(docId);
    }

    @Override
    public List<AiKnowledgeChunk> findByDocId(Long docId) {
        return baseDao.listByDocId(docId).stream().map(AiKnowledgeConverter::toChunk).toList();
    }

    @Override
    public List<AiKnowledgeChunk> findPage(Long docId, int offset, int limit) {
        return baseDao.listPage(docId, offset, limit).stream().map(AiKnowledgeConverter::toChunk).toList();
    }

    @Override
    public long countByDocId(Long docId) {
        return baseDao.countByDocId(docId);
    }

    @Override
    public List<AiKnowledgeChunk> findNeighbors(Long docId, int chunkIndex) {
        return baseDao.listNeighbors(docId, chunkIndex).stream().map(AiKnowledgeConverter::toChunk).toList();
    }

    @Override
    public List<KnowledgeChunkHit> lexicalTsRankSearch(String tsQuery, Long docId, Long kbId,
                                                       List<Long> allowedKbIds, int limit) {
        return baseDao.lexicalTsRankSearch(tsQuery, docId, kbId, allowedKbIds, limit);
    }

    @Override
    public List<KnowledgeChunkHit> lexicalBm25Search(String query, Long docId, Long kbId, List<Long> allowedKbIds,
                                                     int limit) {
        return baseDao.lexicalBm25Search(query, docId, kbId, allowedKbIds, limit);
    }

    @Override
    public String tokenizeJieba(String text) {
        return baseDao.tokenizeJieba(text);
    }

    @Override
    public List<KnowledgeChunkHit> vectorSearch(String queryVector, String embeddingModel, double maxDistance,
                                                Long docId, Long kbId, List<Long> allowedKbIds, int limit) {
        return baseDao.vectorSearch(queryVector, embeddingModel, maxDistance, docId, kbId, allowedKbIds, limit);
    }
}