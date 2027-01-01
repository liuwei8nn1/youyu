package com.youyu.ai.domain.repository;

import com.youyu.ai.domain.model.AiKnowledgeBase;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AI 知识库及用户授权仓储端口。
 */
public interface AiKnowledgeBaseRepository {

    Long save(AiKnowledgeBase base);

    int update(AiKnowledgeBase base);

    Optional<AiKnowledgeBase> findById(Long id);

    /** 锁定未删除的知识库行（SELECT ... FOR UPDATE，调用方负责事务） */
    Optional<AiKnowledgeBase> findByIdForUpdate(Long id);

    List<AiKnowledgeBase> listAll();

    /** 按 ID 批量查知识库摘要信息（只查展示所需列，按 id 升序） */
    List<AiKnowledgeBase> findSummariesByIds(Collection<Long> ids);

    /** 全部未删除知识库 ID（轻量投影，按 id 升序） */
    List<Long> listAllIds();

    boolean existsByName(String name, Long excludeId);

    /** 统计未删除文档数：用于列表展示与删除前保护 */
    long countDocs(Long kbId);

    /** 批量统计各知识库未删除文档数，仅返回有资料的库（无记录视为 0） */
    Map<Long, Long> countDocsByKbIds(Collection<Long> kbIds);

    List<Long> findGrantUserIds(Long kbId);

    /** 批量查询各知识库的授权用户，避免列表逐库查询 */
    Map<Long, List<Long>> findGrantUserIdsByKbIds(Collection<Long> kbIds);

    /** 全量替换某知识库的授权用户（调用方负责事务） */
    void replaceGrants(Long kbId, Collection<Long> userIds);

    /**
     * 当前用户可检索的知识库 ID：PUBLIC、自己是 owner、或被显式授权的 RESTRICTED 库。
     * 返回空列表表示没有任何可检索知识库。
     */
    List<Long> findAccessibleKbIds(Long userId);

    /** 逻辑删除知识库（授权由调用方先清理） */
    boolean removeById(Long id);
}
