package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.AiCallRecordQueryRequest;
import com.youyu.ai.application.dto.AiConversationQueryRequest;
import com.youyu.ai.application.dto.AiUsageStatsQueryRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.model.TurnContextSnapshot;
import com.youyu.ai.domain.query.AiCallRecordQuery;
import com.youyu.ai.domain.query.AiConversationQuery;
import com.youyu.ai.domain.query.AiUsageStatsQuery;
import com.youyu.ai.domain.repository.AiObservabilityRepository;
import com.youyu.ai.domain.repository.AiToolCallRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.interfaces.vo.AiCallRecordVO;
import com.youyu.ai.interfaces.vo.AiConversationDetailVO;
import com.youyu.ai.interfaces.vo.AiConversationTraceVO;
import com.youyu.ai.interfaces.vo.AiTurnTraceVO;
import com.youyu.ai.interfaces.vo.AiUsageStatVO;
import com.youyu.ai.interfaces.vo.MessageVO;
import com.youyu.ai.interfaces.vo.ToolCallVO;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 运行观测只读应用服务（管理端）：调用账本、用量日统计、会话追踪详情。
 * <p>
 * 所有接口只读，不提供删除/修改；会话详情按会话 → 轮次聚合消息、检索快照、工具调用与调用账本。
 */
@Service
public class AiObservabilityApplicationService {

    @Resource
    private AiObservabilityRepository observabilityRepository;
    @Resource
    private ChatMessageRepository chatMessageRepository;
    @Resource
    private AiToolCallRepository aiToolCallRepository;

    public Page<AiCallRecordVO> pageCallRecords(Page<?> page, AiCallRecordQueryRequest request) {
        AiCallRecordQuery query = new AiCallRecordQuery(
                request == null ? null : request.getUserId(),
                request == null ? null : request.getConversationId(),
                request == null ? null : request.getTurnId(),
                request == null ? null : request.getSceneCode(),
                request == null ? null : request.getProviderCode(),
                request == null ? null : request.getCallType(),
                request == null ? null : request.getModel(),
                request == null ? null : request.getStatus(),
                request == null ? null : request.getTraceId(),
                request == null ? null : request.getStartTime(),
                request == null ? null : request.getEndTime());
        return observabilityRepository.pageCallRecords(page, query)
                .transform(record -> AiCallRecordVO.of(record, false));
    }

    public AiCallRecordVO callRecordDetail(Long id) {
        AiCallRecord record = observabilityRepository.findCallRecord(id)
                .orElseThrow(() -> BusinessFaultException.of(AiI18nKey.AI_TRACE_CALL_RECORD_NOT_FOUND));
        return AiCallRecordVO.of(record, true);
    }

    public Page<AiUsageStatVO> pageUsageStats(Page<?> page, AiUsageStatsQueryRequest request) {
        AiUsageStatsQuery query = new AiUsageStatsQuery(
                request == null ? null : request.getUserId(),
                request == null ? null : request.getSceneCode(),
                request == null ? null : request.getStartDate(),
                request == null ? null : request.getEndDate());
        return observabilityRepository.pageUsageStats(page, query).transform(AiUsageStatVO::of);
    }

    public Page<AiConversationTraceVO> pageConversations(Page<?> page, AiConversationQueryRequest request) {
        AiConversationQuery query = new AiConversationQuery(
                request == null ? null : request.getUserId(),
                request == null ? null : request.getKeyword(),
                request == null ? null : request.getStatus(),
                request == null ? null : request.getStartTime(),
                request == null ? null : request.getEndTime());
        return observabilityRepository.pageConversations(page, query).transform(AiConversationTraceVO::of);
    }

    public AiConversationDetailVO conversationDetail(Long conversationId) {
        Conversation conversation = observabilityRepository.findConversation(conversationId)
                .orElseThrow(() -> BusinessFaultException.of(AiI18nKey.AI_TRACE_CONVERSATION_NOT_FOUND));
        List<ChatTurn> turns = observabilityRepository.listTurnsByConversation(conversationId);
        List<ChatMessage> messages = chatMessageRepository.listByConversation(conversationId);
        List<AiToolCall> toolCalls = aiToolCallRepository.listByConversationId(conversationId);
        List<AiCallRecord> callRecords = observabilityRepository.listCallRecordsByConversation(conversationId);

        Map<Long, List<ChatMessage>> messagesByTurn = new HashMap<>();
        for (ChatMessage message : messages) {
            if (message.getTurnId() != null) {
                messagesByTurn.computeIfAbsent(message.getTurnId(), key -> new ArrayList<>()).add(message);
            }
        }
        Map<Long, List<AiToolCall>> toolCallsByTurn = new HashMap<>();
        for (AiToolCall call : toolCalls) {
            if (call.getTurnId() != null) {
                toolCallsByTurn.computeIfAbsent(call.getTurnId(), key -> new ArrayList<>()).add(call);
            }
        }
        Map<Long, List<AiCallRecord>> callRecordsByTurn = new HashMap<>();
        for (AiCallRecord record : callRecords) {
            if (record.getTurnId() != null) {
                callRecordsByTurn.computeIfAbsent(record.getTurnId(), key -> new ArrayList<>()).add(record);
            }
        }

        List<AiTurnTraceVO> turnVOs = new ArrayList<>();
        for (ChatTurn turn : turns) {
            turnVOs.add(toTurnTrace(turn,
                    messagesByTurn.getOrDefault(turn.getId(), List.of()),
                    toolCallsByTurn.getOrDefault(turn.getId(), List.of()),
                    callRecordsByTurn.getOrDefault(turn.getId(), List.of())));
        }
        return AiConversationDetailVO.of(conversation, turnVOs);
    }

    private AiTurnTraceVO toTurnTrace(ChatTurn turn, List<ChatMessage> messages,
                                      List<AiToolCall> toolCalls, List<AiCallRecord> callRecords) {
        AiTurnTraceVO vo = new AiTurnTraceVO();
        vo.setId(turn.getId());
        vo.setConversationId(turn.getConversationId());
        vo.setUserId(turn.getUserId());
        vo.setStatus(turn.getStatus());
        vo.setErrorCode(turn.getErrorCode());
        vo.setIntent(turn.getIntent());
        vo.setNeedRetrieval(turn.isNeedRetrieval() ? 1 : 0);
        vo.setRewrittenQuery(turn.getRewrittenQuery());
        vo.setKeywords(turn.getKeywords());
        vo.setDegradedCode(turn.getDegradedCode());
        vo.setCreateTime(turn.getCreateTime());
        vo.setRetrievalMode(turn.getRetrievalMode());
        vo.setLexicalStrategy(turn.getLexicalStrategy());
        vo.setQueryTokens(turn.getQueryTokens());
        vo.setEmbeddingModel(turn.getEmbeddingModel());
        vo.setLexicalAvailable(turn.isLexicalAvailable() ? 1 : 0);
        vo.setVectorAvailable(turn.isVectorAvailable() ? 1 : 0);
        vo.setRetrievalElapsedMs(turn.getRetrievalElapsedMs());
        vo.setSelectedChunks(turn.getSelectedChunks());
        vo.setCandidateChunks(turn.getCandidateChunks());
        vo.setContextSnapshot(turn.getContextSnapshot());
        vo.setTraceId(turn.getTraceId());

        TurnContextSnapshot snapshot = TurnContextSnapshot.parse(turn.getContextSnapshot());
        for (ChatMessage message : messages) {
            if (ChatMessage.ROLE_USER.equals(message.getRole()) && vo.getUserMessage() == null) {
                vo.setUserMessage(MessageVO.of(message, snapshot.productId(), List.of()));
            } else if (ChatMessage.ROLE_ASSISTANT.equals(message.getRole()) && vo.getAssistantMessage() == null) {
                vo.setAssistantMessage(MessageVO.of(message, snapshot.productId(), List.of()));
            }
        }
        vo.setToolCalls(toolCalls.stream().map(ToolCallVO::of).toList());
        vo.setCallRecords(callRecords.stream().map(record -> AiCallRecordVO.of(record, false)).toList());
        return vo;
    }
}