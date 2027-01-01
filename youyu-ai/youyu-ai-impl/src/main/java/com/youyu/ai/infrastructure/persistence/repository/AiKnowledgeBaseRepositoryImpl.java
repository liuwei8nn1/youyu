package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.ai.domain.model.AiKnowledgeBase;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiKnowledgeBaseConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeBaseDO;
import com.youyu.ai.infrastructure.persistence.entity.AiKnowledgeDocDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiKnowledgeBaseMapper;
import com.youyu.ai.infrastructure.persistence.mapper.AiKnowledgeDocMapper;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * AI 知识库及用户授权仓储实现。
 */
@Repository
public class AiKnowledgeBaseRepositoryImpl
        extends BaseRepositoryImpl<AiKnowledgeBaseDO, AiKnowledgeBaseMapper, Long>
        implements AiKnowledgeBaseRepository {

    private static final String[] SUMMARY_COLUMNS = {
            "id", "name", "description", "visibility", "owner_id", "create_time", "update_time"
    };

    @Resource
    private AiKnowledgeDocMapper docMapper;

    @Override
    public Long save(AiKnowledgeBase base) {
        AiKnowledgeBaseDO entity = AiKnowledgeBaseConverter.toDO(base);
        super.save(entity);
        return entity.getId();
    }

    @Override
    public int update(AiKnowledgeBase base) {
        // 显式 set 以便把 description 清空为 NULL；MyBatis-Plus updateById 会跳过 null 字段。
        return baseDao.update(null, new UpdateWrapper<AiKnowledgeBaseDO>()
                .eq("id", base.getId())
                .set("name", base.getName())
                .set("description", base.getDescription())
                .set("visibility", base.getVisibility())
                .set("update_time", LocalDateTime.now()));
    }

    @Override
    public Optional<AiKnowledgeBase> findById(Long id) {
        AiKnowledgeBaseDO entity = baseDao.selectOne(new QueryWrapper<AiKnowledgeBaseDO>()
                .select(SUMMARY_COLUMNS)
                .eq("id", id));
        return Optional.ofNullable(AiKnowledgeBaseConverter.toBase(entity));
    }

    @Override
    public Optional<AiKnowledgeBase> findByIdForUpdate(Long id) {
        return Optional.ofNullable(AiKnowledgeBaseConverter.toBase(baseDao.selectForUpdate(id)));
    }

    @Override
    public List<AiKnowledgeBase> listAll() {
        List<AiKnowledgeBaseDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeBaseDO>()
                .select(SUMMARY_COLUMNS)
                .orderByAsc("id"));
        return list.stream().map(AiKnowledgeBaseConverter::toBase).toList();
    }

    @Override
    public List<AiKnowledgeBase> findSummariesByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> distinctIds = new ArrayList<>(new LinkedHashSet<>(
                ids.stream().filter(Objects::nonNull).toList()));
        if (distinctIds.isEmpty()) {
            return List.of();
        }
        List<AiKnowledgeBaseDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeBaseDO>()
                .select(SUMMARY_COLUMNS)
                .in("id", distinctIds)
                .orderByAsc("id"));
        return list.stream().map(AiKnowledgeBaseConverter::toBase).toList();
    }

    @Override
    public List<Long> listAllIds() {
        List<AiKnowledgeBaseDO> list = baseDao.selectList(new QueryWrapper<AiKnowledgeBaseDO>()
                .select("id")
                .orderByAsc("id"));
        return list.stream().map(AiKnowledgeBaseDO::getId).filter(Objects::nonNull).toList();
    }

    @Override
    public boolean existsByName(String name, Long excludeId) {
        QueryWrapper<AiKnowledgeBaseDO> query = new QueryWrapper<AiKnowledgeBaseDO>()
                .eq(AiKnowledgeBaseDO.NAME, name);
        if (excludeId != null) {
            query.ne("id", excludeId);
        }
        return baseDao.selectCount(query) > 0;
    }

    @Override
    public long countDocs(Long kbId) {
        return docMapper.selectCount(new QueryWrapper<AiKnowledgeDocDO>()
                .eq(AiKnowledgeDocDO.KB_ID, kbId));
    }

    @Override
    public Map<Long, Long> countDocsByKbIds(Collection<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : baseDao.countDocsByKbIds(kbIds)) {
            counts.put(((Number) row.get("kb_id")).longValue(), ((Number) row.get("doc_count")).longValue());
        }
        return counts;
    }

    @Override
    public List<Long> findGrantUserIds(Long kbId) {
        return baseDao.selectGrantUserIds(kbId);
    }

    @Override
    public Map<Long, List<Long>> findGrantUserIdsByKbIds(Collection<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> grants = new LinkedHashMap<>();
        for (Map<String, Object> row : baseDao.selectGrantUserIdsByKbIds(kbIds)) {
            Long kbId = ((Number) row.get("kb_id")).longValue();
            Long userId = ((Number) row.get("user_id")).longValue();
            grants.computeIfAbsent(kbId, key -> new ArrayList<>()).add(userId);
        }
        return grants;
    }

    @Override
    @Transactional
    public void replaceGrants(Long kbId, Collection<Long> userIds) {
        baseDao.deleteGrants(kbId);
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(userIds));
        baseDao.insertGrants(kbId, distinct);
    }

    @Override
    public List<Long> findAccessibleKbIds(Long userId) {
        if (userId == null) {
            return List.of();
        }
        return baseDao.selectAccessibleKbIds(userId);
    }

    @Override
    public boolean removeById(Long id) {
        return deleteById(id);
    }
}