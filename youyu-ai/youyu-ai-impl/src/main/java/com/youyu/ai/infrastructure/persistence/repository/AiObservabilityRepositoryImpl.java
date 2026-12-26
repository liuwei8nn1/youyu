package com.youyu.ai.infrastructure.persistence.repository;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiUsageStat;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.query.AiCallRecordQuery;
import com.youyu.ai.domain.query.AiConversationQuery;
import com.youyu.ai.domain.query.AiUsageStatsQuery;
import com.youyu.ai.domain.repository.AiObservabilityRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiCallRecordConverter;
import com.youyu.ai.infrastructure.persistence.converter.AiTurnConverter;
import com.youyu.ai.infrastructure.persistence.converter.AiUsageStatsConverter;
import com.youyu.ai.infrastructure.persistence.converter.ConversationConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiCallRecordDO;
import com.youyu.ai.infrastructure.persistence.entity.AiTurnDO;
import com.youyu.ai.infrastructure.persistence.entity.AiUsageStatsDO;
import com.youyu.ai.infrastructure.persistence.entity.ConversationDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiCallRecordMapper;
import com.youyu.ai.infrastructure.persistence.mapper.AiTurnMapper;
import com.youyu.ai.infrastructure.persistence.mapper.AiUsageStatsMapper;
import com.youyu.ai.infrastructure.persistence.mapper.ConversationMapper;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Optional;

/**
 * AI 运行观测只读查询实现：复用现有 Mapper 的 Wrapper 查询能力，不新增写入口。
 */
@Repository
public class AiObservabilityRepositoryImpl
        extends BaseRepositoryImpl<AiCallRecordDO, AiCallRecordMapper, Long>
        implements AiObservabilityRepository {

    @Resource
    private AiCallRecordMapper aiCallRecordMapper;
    @Resource
    private AiUsageStatsMapper aiUsageStatsMapper;
    @Resource
    private ConversationMapper conversationMapper;
    @Resource
    private AiTurnMapper aiTurnMapper;

    @Override
    public Page<AiCallRecord> pageCallRecords(Page<?> page, AiCallRecordQuery query) {
        SmartQueryWrapper<AiCallRecordDO> wrapper = new SmartQueryWrapper<>();
        if (query != null) {
            if (query.userId() != null) {
                wrapper.eq(AiCallRecordDO.USER_ID, query.userId());
            }
            if (query.conversationId() != null) {
                wrapper.eq(AiCallRecordDO.CONVERSATION_ID, query.conversationId());
            }
            if (query.turnId() != null) {
                wrapper.eq(AiCallRecordDO.TURN_ID, query.turnId());
            }
            if (StringUtils.hasText(query.sceneCode())) {
                wrapper.eq(AiCallRecordDO.SCENE_CODE, query.sceneCode().trim());
            }
            if (StringUtils.hasText(query.providerCode())) {
                wrapper.eq(AiCallRecordDO.PROVIDER_CODE, query.providerCode().trim());
            }
            if (StringUtils.hasText(query.callType())) {
                wrapper.eq(AiCallRecordDO.CALL_TYPE, query.callType().trim());
            }
            if (StringUtils.hasText(query.model())) {
                wrapper.like(AiCallRecordDO.MODEL, query.model().trim());
            }
            if (query.status() != null) {
                wrapper.eq(AiCallRecordDO.STATUS, query.status());
            }
            if (StringUtils.hasText(query.traceId())) {
                wrapper.eq(AiCallRecordDO.TRACE_ID, query.traceId().trim());
            }
            if (query.startTime() != null) {
                wrapper.ge(BaseDO.CREATE_TIME, query.startTime());
            }
            if (query.endTime() != null) {
                wrapper.le(BaseDO.CREATE_TIME, query.endTime());
            }
        }
        wrapper.orderByDesc(BaseDO.CREATE_TIME).orderByDesc(BaseDO.ID);
        return selectPage(page, wrapper).transform(AiCallRecordConverter::toDomain);
    }

    @Override
    public Optional<AiCallRecord> findCallRecord(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(AiCallRecordConverter.toDomain(aiCallRecordMapper.selectById(id)));
    }

    @Override
    public List<AiCallRecord> listCallRecordsByConversation(Long conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        List<AiCallRecordDO> rows = aiCallRecordMapper.selectList(new SmartQueryWrapper<AiCallRecordDO>()
                .eq(AiCallRecordDO.CONVERSATION_ID, conversationId)
                .orderByAsc(AiCallRecordDO.TURN_ID)
                .orderByAsc(BaseDO.ID));
        return rows.stream().map(AiCallRecordConverter::toDomain).toList();
    }

    @Override
    public Page<AiUsageStat> pageUsageStats(Page<?> page, AiUsageStatsQuery query) {
        SmartQueryWrapper<AiUsageStatsDO> wrapper = new SmartQueryWrapper<>();
        if (query != null) {
            if (query.userId() != null) {
                wrapper.eq(AiUsageStatsDO.USER_ID, query.userId());
            }
            if (StringUtils.hasText(query.sceneCode())) {
                wrapper.eq(AiUsageStatsDO.SCENE_CODE, query.sceneCode().trim());
            }
            if (query.startDate() != null) {
                wrapper.ge(AiUsageStatsDO.STAT_DATE, query.startDate());
            }
            if (query.endDate() != null) {
                wrapper.le(AiUsageStatsDO.STAT_DATE, query.endDate());
            }
        }
        wrapper.orderByDesc(AiUsageStatsDO.STAT_DATE).orderByDesc(AiUsageStatsDO.COST_MICROS)
                .orderByDesc(BaseDO.ID);
        Page<AiUsageStatsDO> paged = new Page<>(page.getCurrent(), page.getSize());
        Page<AiUsageStatsDO> result = aiUsageStatsMapper.selectPage(paged, wrapper);
        return result.transform(AiUsageStatsConverter::toDomain);
    }

    @Override
    public Page<Conversation> pageConversations(Page<?> page, AiConversationQuery query) {
        SmartQueryWrapper<ConversationDO> wrapper = new SmartQueryWrapper<>();
        if (query != null) {
            if (query.userId() != null) {
                wrapper.eq(ConversationDO.USER_ID, query.userId());
            }
            if (StringUtils.hasText(query.keyword())) {
                wrapper.like(ConversationDO.TITLE, query.keyword().trim());
            }
            if (query.status() != null) {
                wrapper.eq(ConversationDO.STATUS, query.status());
            }
            if (query.startTime() != null) {
                wrapper.ge(BaseDO.CREATE_TIME, query.startTime());
            }
            if (query.endTime() != null) {
                wrapper.le(BaseDO.CREATE_TIME, query.endTime());
            }
        }
        wrapper.orderByDesc(BaseDO.UPDATE_TIME).orderByDesc(BaseDO.ID);
        Page<ConversationDO> paged = new Page<>(page.getCurrent(), page.getSize());
        Page<ConversationDO> result = conversationMapper.selectPage(paged, wrapper);
        return result.transform(ConversationConverter::toDomain);
    }

    @Override
    public Optional<Conversation> findConversation(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(ConversationConverter.toDomain(conversationMapper.selectById(id)));
    }

    @Override
    public List<ChatTurn> listTurnsByConversation(Long conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        List<AiTurnDO> rows = aiTurnMapper.selectList(new SmartQueryWrapper<AiTurnDO>()
                .eq(AiTurnDO.CONVERSATION_ID, conversationId)
                .orderByAsc(BaseDO.ID));
        return rows.stream().map(AiTurnConverter::toDomain).toList();
    }
}