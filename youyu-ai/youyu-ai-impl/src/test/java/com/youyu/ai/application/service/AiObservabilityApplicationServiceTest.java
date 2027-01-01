package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.repository.AiObservabilityRepository;
import com.youyu.ai.domain.repository.AiToolCallRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.interfaces.vo.AiCallRecordVO;
import com.youyu.ai.interfaces.vo.AiConversationDetailVO;
import com.youyu.ai.interfaces.vo.AiTurnTraceVO;
import com.youyu.common.exception.BusinessFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * AI 运行观测只读服务：会话详情聚合与账本正文开关。
 */
class AiObservabilityApplicationServiceTest {

    private final AiObservabilityRepository observabilityRepository = mock(AiObservabilityRepository.class);
    private final ChatMessageRepository chatMessageRepository = mock(ChatMessageRepository.class);
    private final AiToolCallRepository aiToolCallRepository = mock(AiToolCallRepository.class);
    private final AiObservabilityApplicationService service = new AiObservabilityApplicationService();

    {
        ReflectionTestUtils.setField(service, "observabilityRepository", observabilityRepository);
        ReflectionTestUtils.setField(service, "chatMessageRepository", chatMessageRepository);
        ReflectionTestUtils.setField(service, "aiToolCallRepository", aiToolCallRepository);
    }

    @Test
    @DisplayName("会话详情：按 turnId 聚合用户/助手消息、检索快照、工具调用与调用账本")
    void conversationDetailAggregatesTurn() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 25, 19, 0);
        Conversation conversation = new Conversation(11L, 22L, "订单咨询", 1, 1, now, now, now);
        ChatTurn turn = new ChatTurn(33L, 11L, 22L, 1, null, "PRODUCT_QA", true,
                "查看最近订单", "[\"订单\",\"最近\"]", null, "HYBRID", "BM25",
                "[\"订单\"]", "BAAI/bge-m3", true, true, 120L,
                "[{\"chunkId\":1}]", "[{\"chunkId\":1}]", "{\"productId\":888,\"kbIds\":[]}", "trace-1", now);
        ChatMessage user = new ChatMessage(101L, 11L, 22L, 33L, ChatMessage.ROLE_USER,
                "我最近的订单到哪了", null, null, 0, 0, 0L, now);
        ChatMessage assistant = new ChatMessage(102L, 11L, 22L, 33L, ChatMessage.ROLE_ASSISTANT,
                "已发货", "先查订单", "[]", 12, 8, 900L, now);
        AiToolCall toolCall = new AiToolCall(201L, 33L, 11L, 22L, 1, "tc-1", "queryOrder",
                "{\"limit\":1}", "{\"orderNo\":\"A1\"}", AiToolCall.STATUS_SUCCESS, null, 50L, now);
        AiCallRecord record = AiCallRecord.restore(301L, now, 11L, 33L, 22L, "PRODUCT_QA",
                "dashscope", "chat", "deepseek-v4.1-flash-1017", 12, 8, 0L,
                AiCallRecord.STATUS_SUCCESS, null, 900L, "req", "resp", "trace-1");

        when(observabilityRepository.findConversation(11L)).thenReturn(Optional.of(conversation));
        when(observabilityRepository.listTurnsByConversation(11L)).thenReturn(List.of(turn));
        when(chatMessageRepository.listByConversation(11L)).thenReturn(List.of(user, assistant));
        when(aiToolCallRepository.listByConversationId(11L)).thenReturn(List.of(toolCall));
        when(observabilityRepository.listCallRecordsByConversation(11L)).thenReturn(List.of(record));

        AiConversationDetailVO detail = service.conversationDetail(11L);

        assertEquals(11L, detail.getId());
        assertEquals(1, detail.getTurns().size());
        AiTurnTraceVO vo = detail.getTurns().get(0);
        assertEquals(33L, vo.getId());
        assertEquals("PRODUCT_QA", vo.getIntent());
        assertEquals(1, vo.getNeedRetrieval());
        assertEquals(120L, vo.getRetrievalElapsedMs());
        assertEquals("我最近的订单到哪了", vo.getUserMessage().getContent());
        // 消息表不再存商品 ID，会话详情的 productId 从本轮上下文快照回填
        assertEquals(888L, vo.getUserMessage().getProductId());
        assertEquals(888L, vo.getAssistantMessage().getProductId());
        assertEquals("先查订单", vo.getAssistantMessage().getReasoningContent());
        assertEquals(1, vo.getToolCalls().size());
        assertEquals("queryOrder", vo.getToolCalls().get(0).getToolName());
        assertEquals(1, vo.getCallRecords().size());
        assertEquals(301L, vo.getCallRecords().get(0).getId());
        // 列表聚合时不带正文，避免会话详情里重复返回大段请求/响应
        assertNull(vo.getCallRecords().get(0).getRequestContent());
        assertNull(vo.getCallRecords().get(0).getResponseContent());
    }

    @Test
    @DisplayName("调用账本详情：返回请求与响应正文")
    void callRecordDetailIncludesContent() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 25, 19, 0);
        AiCallRecord record = AiCallRecord.restore(301L, now, 11L, 33L, 22L, "PRODUCT_QA",
                "dashscope", "chat", "deepseek-v4.1-flash-1017", 12, 8, 0L,
                AiCallRecord.STATUS_SUCCESS, null, 900L, "request-body", "response-body", "trace-1");
        when(observabilityRepository.findCallRecord(301L)).thenReturn(Optional.of(record));

        AiCallRecordVO vo = service.callRecordDetail(301L);

        assertEquals("request-body", vo.getRequestContent());
        assertEquals("response-body", vo.getResponseContent());
        assertEquals(20, vo.getTotalTokens());
        assertEquals(now, vo.getCreateTime());
    }

    @Test
    @DisplayName("会话不存在：抛业务异常")
    void conversationNotFoundThrows() {
        when(observabilityRepository.findConversation(999L)).thenReturn(Optional.empty());

        BusinessFaultException ex = assertThrows(BusinessFaultException.class,
                () -> service.conversationDetail(999L));
        assertTrue(ex.getMessage() != null && !ex.getMessage().isBlank());
    }
}