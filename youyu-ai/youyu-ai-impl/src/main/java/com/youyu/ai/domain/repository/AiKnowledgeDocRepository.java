package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.KnowledgeChunkParams;
import com.youyu.ai.domain.model.KnowledgeDocTitle;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 知识库资料仓储端口。
 */
public interface AiKnowledgeDocRepository {

    Long save(AiKnowledgeDoc doc);

    Optional<AiKnowledgeDoc> findById(Long id);

    Optional<AiKnowledgeDoc> findByContentHash(String contentHash);

    /** 同一知识库内按内容指纹查重 */
    Optional<AiKnowledgeDoc> findByKbIdAndContentHash(Long kbId, String contentHash);

    /** 全部未删除资料（不含 raw_text 大字段），按 update_time DESC, id DESC */
    List<AiKnowledgeDoc> findAllSummaries();

    /** 指定知识库下的未删除资料摘要，按 update_time DESC, id DESC */
    List<AiKnowledgeDoc> findSummariesByKbIds(List<Long> kbIds);

    /** 指定知识库下各取最多 limitPerKb 条 READY 资料标题（轻量投影，不走完整资料转换，规划清单展示用） */
    List<KnowledgeDocTitle> findReadyTitlesByKbIds(List<Long> kbIds, int limitPerKb);

    /** 按 id 批量取资料摘要（不含 raw_text 大字段）：会话回答的来源回填 effectiveAt 用 */
    List<AiKnowledgeDoc> findSummariesByIds(List<Long> ids);

    /**
     * 认领一批 PENDING 资料：短事务内 FOR UPDATE SKIP LOCKED 选 id，再 CAS 成 PROCESSING。
     * 数量由调用方按空闲工作槽位传入。
     */
    List<Long> claimPending(int limit, LocalDateTime now);

    /** 当前状态（轻量查询，不载入 raw_text）；不存在 / 已删除返回 null */
    String findStatus(Long id);

    /** 更新处理进度（WHERE status = 'PROCESSING'；已停止 / 删除返回 0） */
    int updateProgress(Long id, int processed, int total, LocalDateTime now);

    /** 处理失败恢复：chunk_count>0 恢复 READY，否则 FAILED；带 error_code */
    int recoverOnFailure(Long id, String errorCode, LocalDateTime now);

    /** 手动停止处理：chunk_count>0 恢复 READY，否则 FAILED(CANCELLED)；CAS 要求当前为 PROCESSING */
    int markStopped(Long id, LocalDateTime now);

    /** 成功事务内写终态 + raw_text + chunk_config_hash；WHERE 命中 0 行说明资料已删或状态被改，调用方须回滚 */
    int markReady(Long id, int chunkCount, String embeddingModel, String rawText, String chunkConfigHash,
                  LocalDateTime now);

    /** READY / FAILED → PENDING（CAS），不强制回源解析，返回命中行数 */
    int markPending(Long id, LocalDateTime now);

    /** READY / FAILED → PENDING 且标记 reparse_requested=1（强制回源文件重新解析） */
    int markPendingForReparse(Long id, LocalDateTime now);

    /**
     * READY / FAILED → PENDING 并覆盖文档级切块参数（同时清空 TXT maxTokens，保留旧 chunk_config_hash 使处理链路按 raw_text / 回源重切）
     */
    int markPendingForChunkConfig(Long id, int targetChars, int maxChars, int overlapChars, int minChars,
                                  LocalDateTime now);

    /** 批量 READY / FAILED → PENDING，返回命中行数 */
    int markPendingBatch(List<Long> ids, LocalDateTime now);

    /** 逻辑删除（@TableLogic），返回是否命中 */
    boolean removeById(Long id);

    /**
     * 评测临时资料：直接以 PROCESSING + raw_text 落库，交给生产 ingest 切块/向量化；
     * fileId 使用评测专用标记，删除时按 id + fileId 双重校验，避免误删业务资料。
     */
    Long saveEvaluationFixture(Long kbId, String title, String fileName, String fileId, long fileSize,
                               String contentHash, String rawText, KnowledgeChunkParams params, Long createBy);

    /** 物理删除评测临时资料（须同时匹配 id 与专用 fileId）。 */
    int deleteEvaluationFixture(Long id, String fileId);
}