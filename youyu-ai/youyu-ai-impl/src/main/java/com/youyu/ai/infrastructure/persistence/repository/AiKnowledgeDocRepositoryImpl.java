package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeDocTitle;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiKnowledgeConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocDO;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocTitleDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiKnowledgeDocMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 知识库资料仓储实现。
 */
@Repository
public class AiKnowledgeDocRepositoryImpl
        extends BaseRepositoryImpl<AiKnowledgeDocDO, AiKnowledgeDocMapper, Long>
        implements AiKnowledgeDocRepository {

    /** 列表不查 raw_text 大字段，详情再按 id 回源 */
    private static final String[] SUMMARY_COLUMNS = {
            "id", "kb_id", "title", "file_name", "file_id", "file_ext", "file_size", "content_hash", "status",
            "chunk_count", "error_code", "effective_at", "embedding_model", "chunk_config_hash",
            "txt_separator", "max_tokens", "target_chars", "max_chars", "overlap_chars", "min_chars",
            "processed_chunks", "total_chunks",
            "create_time", "update_time", "create_by", "update_by"
    };

    @Override
    public Long save(AiKnowledgeDoc doc) {
        AiKnowledgeDocDO entity = AiKnowledgeConverter.toDocDO(doc);
        super.save(entity);
        return entity.getId();
    }

    @Override
    public Optional<AiKnowledgeDoc> findById(Long id) {
        return Optional.ofNullable(AiKnowledgeConverter.toDoc(get(id)));
    }

    @Override
    public Optional<AiKnowledgeDoc> findByContentHash(String contentHash) {
        AiKnowledgeDocDO entity = baseDao.selectOne(new QueryWrapper<AiKnowledgeDocDO>()
                .eq(AiKnowledgeDocDO.CONTENT_HASH, contentHash)
                .last("LIMIT 1"));
        return Optional.ofNullable(AiKnowledgeConverter.toDoc(entity));
    }

    @Override
    public Optional<AiKnowledgeDoc> findByKbIdAndContentHash(Long kbId, String contentHash) {
        AiKnowledgeDocDO entity = baseDao.selectOne(new QueryWrapper<AiKnowledgeDocDO>()
                .eq(AiKnowledgeDocDO.KB_ID, kbId)
                .eq(AiKnowledgeDocDO.CONTENT_HASH, contentHash)
                .last("LIMIT 1"));
        return Optional.ofNullable(AiKnowledgeConverter.toDoc(entity));
    }

    @Override
    public List<AiKnowledgeDoc> findAllSummaries() {
        List<AiKnowledgeDocDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeDocDO>()
                .select(SUMMARY_COLUMNS)
                .orderByDesc("update_time")
                .orderByDesc("id"));
        return list.stream().map(AiKnowledgeConverter::toDoc).toList();
    }

    @Override
    public List<AiKnowledgeDoc> findSummariesByKbIds(List<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return List.of();
        }
        List<AiKnowledgeDocDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeDocDO>()
                .select(SUMMARY_COLUMNS)
                .in(AiKnowledgeDocDO.KB_ID, kbIds)
                .orderByDesc("update_time")
                .orderByDesc("id"));
        return list.stream().map(AiKnowledgeConverter::toDoc).toList();
    }

    @Override
    public List<KnowledgeDocTitle> findReadyTitlesByKbIds(List<Long> kbIds, int limitPerKb) {
        if (kbIds == null || kbIds.isEmpty() || limitPerKb <= 0) {
            return List.of();
        }
        List<AiKnowledgeDocTitleDO> list = baseDao.selectReadyTitlesByKbIds(kbIds, limitPerKb);
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        return list.stream()
                .filter(Objects::nonNull)
                .map(row -> new KnowledgeDocTitle(row.getKbId(), row.getTitle()))
                .toList();
    }

    @Override
    public List<AiKnowledgeDoc> findSummariesByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<AiKnowledgeDocDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeDocDO>()
                .select(SUMMARY_COLUMNS)
                .in(AiKnowledgeDocDO.ID, ids));
        return list.stream().map(AiKnowledgeConverter::toDoc).toList();
    }

    /**
     * 认领事务要短：FOR UPDATE 行锁直到本方法事务提交；PROCESSING 状态提交后立即由虚拟线程执行。
     */
    @Override
    @Transactional
    public List<Long> claimPending(int limit, LocalDateTime now) {
        if (limit <= 0) {
            return List.of();
        }
        List<Long> ids = baseDao.lockPendingIds(limit);
        if (ids.isEmpty()) {
            return ids;
        }
        baseDao.markProcessing(ids, now);
        return ids;
    }

    @Override
    public String findStatus(Long id) {
        return baseDao.selectStatus(id);
    }

    @Override
    public int updateProgress(Long id, int processed, int total, LocalDateTime now) {
        return baseDao.updateProgress(id, processed, total, now);
    }

    @Override
    public int recoverOnFailure(Long id, String errorCode, LocalDateTime now) {
        return baseDao.recoverOnFailure(id, errorCode, now);
    }

    @Override
    public int markStopped(Long id, LocalDateTime now) {
        return baseDao.markStopped(id, now);
    }

    @Override
    public int markReady(Long id, int chunkCount, String embeddingModel, String rawText, String chunkConfigHash,
                         LocalDateTime now) {
        return baseDao.markReady(id, chunkCount, embeddingModel, rawText, chunkConfigHash, now);
    }

    @Override
    public int markPending(Long id, LocalDateTime now) {
        return baseDao.markPending(id, now);
    }

    @Override
    public int markPendingForReparse(Long id, LocalDateTime now) {
        return baseDao.markPendingForReparse(id, now);
    }

    @Override
    public int markPendingForChunkConfig(Long id, int targetChars, int maxChars, int overlapChars, int minChars,
                                         LocalDateTime now) {
        return baseDao.markPendingForChunkConfig(id, targetChars, maxChars, overlapChars, minChars, now);
    }

    @Override
    public int markPendingBatch(List<Long> ids, LocalDateTime now) {
        if (ids.isEmpty()) {
            return 0;
        }
        return baseDao.markPendingBatch(ids, now);
    }

    @Override
    public boolean removeById(Long id) {
        return deleteById(id);
    }

    @Override
    public Long saveEvaluationFixture(Long kbId, String title, String fileName, String fileId, long fileSize,
                                      String contentHash, String rawText, KnowledgeChunkParams params,
                                      Long createBy) {
        AiKnowledgeDocDO entity = new AiKnowledgeDocDO();
        entity.setKbId(kbId);
        entity.setTitle(title);
        entity.setFileName(fileName);
        entity.setFileId(fileId);
        entity.setFileExt("md");
        entity.setFileSize(fileSize);
        entity.setContentHash(contentHash);
        entity.setStatus(AiKnowledgeDoc.STATUS_PROCESSING);
        entity.setChunkCount(0);
        entity.setRawText(rawText);
        entity.setTargetChars(params.targetChars());
        entity.setMaxChars(params.maxChars());
        entity.setOverlapChars(params.overlapChars());
        entity.setMinChars(params.minChars());
        entity.setReparseRequested(0);
        entity.setProcessedChunks(0);
        entity.setTotalChunks(0);
        entity.setCreateBy(createBy);
        entity.setUpdateBy(createBy);
        baseDao.insert(entity);
        return entity.getId();
    }

    @Override
    public int deleteEvaluationFixture(Long id, String fileId) {
        return baseDao.deleteEvaluationFixture(id, fileId);
    }
}