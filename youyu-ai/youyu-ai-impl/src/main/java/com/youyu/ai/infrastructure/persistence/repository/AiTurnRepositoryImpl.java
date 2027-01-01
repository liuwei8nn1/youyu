package com.youyu.ai.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.repository.AiTurnRepository;
import com.youyu.ai.infrastructure.persistence.converter.AiTurnConverter;
import com.youyu.ai.infrastructure.persistence.entity.AiTurnDO;
import com.youyu.ai.infrastructure.persistence.mapper.AiTurnMapper;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.framework.datasource.mybatis.BaseRepositoryImpl;
import com.youyu.framework.datasource.mybatis.SmartQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * AI 会话轮次仓储实现。
 */
@Repository
public class AiTurnRepositoryImpl
        extends BaseRepositoryImpl<AiTurnDO, AiTurnMapper, Long>
        implements AiTurnRepository {

    private static final String EMPTY_JSON_ARRAY = "[]";

    private static final String EMPTY_JSON_OBJECT = "{}";

    /** Wrapper 直写 JSONB 列时必须显式带 typeHandler，字段上的注解对 UpdateWrapper 不生效 */
    private static final String JSONB_MAPPING = "typeHandler=com.youyu.framework.datasource.mybatis.JsonbStringTypeHandler";

    @Resource
    private AiTurnMapper aiTurnMapper;

    @Override
    public Long insertRunning(Long conversationId, Long userId, String traceId) {
        AiTurnDO entity = new AiTurnDO();
        entity.setConversationId(conversationId);
        entity.setUserId(userId);
        entity.setStatus(ChatTurn.STATUS_RUNNING);
        entity.setIntent("UNKNOWN");
        entity.setNeedRetrieval(0);
        entity.setKeywords(EMPTY_JSON_ARRAY);
        entity.setLexicalAvailable(0);
        entity.setVectorAvailable(0);
        entity.setRetrievalElapsedMs(0L);
        entity.setSelectedChunks(EMPTY_JSON_ARRAY);
        entity.setContextSnapshot(EMPTY_JSON_OBJECT);
        entity.setTraceId(traceId);
        aiTurnMapper.insert(entity);
        return entity.getId();
    }

    @Override
    public Optional<ChatTurn> findById(Long turnId) {
        if (turnId == null) {
            return Optional.empty();
        }
        AiTurnDO entity = aiTurnMapper.selectById(turnId);
        return entity == null ? Optional.empty() : Optional.of(AiTurnConverter.toDomain(entity));
    }

    @Override
    public List<ChatTurn> listByConversation(Long conversationId) {
        List<AiTurnDO> rows = aiTurnMapper.selectList(new SmartQueryWrapper<AiTurnDO>()
                .eq(AiTurnDO.CONVERSATION_ID, conversationId)
                .orderByAsc(BaseDO.ID));
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(AiTurnConverter::toDomain).toList();
    }

    @Override
    public List<ChatTurn> listContextSnapshotsByConversation(Long conversationId) {
        List<AiTurnDO> rows = aiTurnMapper.selectList(new SmartQueryWrapper<AiTurnDO>()
                .select(true, List.of("id", AiTurnDO.CONTEXT_SNAPSHOT))
                .eq(AiTurnDO.CONVERSATION_ID, conversationId)
                .orderByAsc(BaseDO.ID));
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream().map(AiTurnConverter::toDomain).toList();
    }

    @Override
    public boolean isRetryableFailedTurn(Long turnId, Long conversationId, Long userId) {
        return aiTurnMapper.countRetryableFailedTurn(turnId, conversationId, userId,
                ChatTurn.STATUS_FAIL, ChatTurn.ERROR_SAVE_FAILED) > 0;
    }

    @Override
    public boolean tryIncrementRetry(Long turnId, Long conversationId, Long userId, String traceId) {
        int rows = aiTurnMapper.update(null, new UpdateWrapper<AiTurnDO>()
                .set(AiTurnDO.STATUS, ChatTurn.STATUS_RUNNING)
                .set(AiTurnDO.ERROR_CODE, null)
                .set(AiTurnDO.TRACE_ID, traceId)
                .setSql("retry_count = retry_count + 1")
                .eq(BaseDO.ID, turnId)
                .eq(AiTurnDO.CONVERSATION_ID, conversationId)
                .eq(AiTurnDO.USER_ID, userId)
                .eq(AiTurnDO.STATUS, ChatTurn.STATUS_FAIL)
                .lt(AiTurnDO.RETRY_COUNT, MAX_RETRIES_PER_TURN));
        return rows > 0;
    }

    @Override
    public void updateResult(ChatTurn turn) {
        if (turn == null || turn.getId() == null) {
            return;
        }
        int rows = aiTurnMapper.update(null, new UpdateWrapper<AiTurnDO>()
                .set(AiTurnDO.STATUS, turn.getStatus())
                .set(AiTurnDO.ERROR_CODE, turn.getErrorCode())
                .set(AiTurnDO.INTENT, turn.getIntent() == null ? "UNKNOWN" : turn.getIntent())
                .set(AiTurnDO.NEED_RETRIEVAL, turn.isNeedRetrieval() ? 1 : 0)
                .set(AiTurnDO.REWRITTEN_QUERY, turn.getRewrittenQuery())
                .set(AiTurnDO.KEYWORDS, turn.getKeywords() == null ? EMPTY_JSON_ARRAY : turn.getKeywords(), JSONB_MAPPING)
                .set(AiTurnDO.DEGRADED_CODE, turn.getDegradedCode())
                .set(AiTurnDO.RETRIEVAL_MODE, turn.getRetrievalMode())
                .set(AiTurnDO.LEXICAL_STRATEGY, turn.getLexicalStrategy())
                .set(AiTurnDO.QUERY_TOKENS, turn.getQueryTokens(), JSONB_MAPPING)
                .set(AiTurnDO.EMBEDDING_MODEL, turn.getEmbeddingModel())
                .set(AiTurnDO.LEXICAL_AVAILABLE, turn.isLexicalAvailable() ? 1 : 0)
                .set(AiTurnDO.VECTOR_AVAILABLE, turn.isVectorAvailable() ? 1 : 0)
                .set(AiTurnDO.RETRIEVAL_ELAPSED_MS, turn.getRetrievalElapsedMs())
                .set(AiTurnDO.SELECTED_CHUNKS,
                        turn.getSelectedChunks() == null ? EMPTY_JSON_ARRAY : turn.getSelectedChunks(), JSONB_MAPPING)
                .set(AiTurnDO.CANDIDATE_CHUNKS, turn.getCandidateChunks(), JSONB_MAPPING)
                .set(AiTurnDO.CONTEXT_SNAPSHOT,
                        turn.getContextSnapshot() == null ? EMPTY_JSON_OBJECT : turn.getContextSnapshot(),
                        JSONB_MAPPING)
                .eq(BaseDO.ID, turn.getId()));
        if (rows == 0) {
            throw new IllegalStateException("AI 轮次结果更新失败，轮次不存在或已删除: turnId=" + turn.getId());
        }
    }

    @Override
    public void deleteByConversation(Long conversationId) {
        aiTurnMapper.delete(new SmartQueryWrapper<AiTurnDO>()
                .eq(AiTurnDO.CONVERSATION_ID, conversationId));
    }
}