package com.youyu.ai.application.service;

import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.dto.ConversationCreateRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatResult;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.model.StreamChunk;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatGateway;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.common.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 商城 AI 助理用例编排（不联网、不落库）。
 * <p>
 * 重点：① 会话归属校验；② 轮数上限；③ 商品上下文按消息落库；
 * ④ 消息正文不受调用日志开关影响；⑤ 事件序列；⑥ 账本两段写与降级/中断结算。
 */
class AiChatApplicationServiceTest {

    private static final long USER = 1001L;
    private static final long OTHER_USER = 9999L;
    private static final long CONVERSATION_ID = 55L;
    private static final long PRODUCT_ID = 888L;

    @Test
    @DisplayName("非本人会话被拒绝")
    void forbidOtherUsersConversation() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, OTHER_USER)).thenReturn(Optional.empty());
        AiChatApplicationService service = service(conversations, mock(ChatMessageRepository.class),
                mock(AiCallRecordRepository.class), streamGateway("ok"));

        assertThrows(DomainException.class,
                () -> service.conversationDetail(OTHER_USER, CONVERSATION_ID));
    }

    @Test
    @DisplayName("新建会话返回数据库生成的主键")
    void createConversationReturnsGeneratedId() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.save(any())).thenReturn(7788L);
        AiChatApplicationService service = service(conversations, mock(ChatMessageRepository.class),
                mock(AiCallRecordRepository.class), streamGateway("ok"));

        ConversationCreateRequest request = new ConversationCreateRequest();
        request.setTitle("测试会话");

        assertEquals(7788L, service.createConversation(USER, request));
    }

    @Test
    @DisplayName("轮数达上限时拒绝续聊")
    void rejectWhenTurnLimitReached() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 20)));
        AiChatApplicationService service = service(conversations, mock(ChatMessageRepository.class),
                mock(AiCallRecordRepository.class), streamGateway("ok"));

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "继续问", null);
        assertThrows(DomainException.class,
                () -> service.streamMessage(USER, request, event -> { }));
    }

    @Test
    @DisplayName("流式问答：事件序列、正文完整落库、账本两段写")
    void streamMessageEmitsEventsAndSettlesLedger() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = service(conversations, messages, ledger,
                streamGateway("你好", "世界"));

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "这个商品怎么样", PRODUCT_ID), events::add);

        // 两个文本片段 → 2 个 delta，随后 sources、done
        assertEquals(4, events.size());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(0).type());
        assertEquals("你好", events.get(0).text());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(1).type());
        assertEquals(ChatStreamEvent.TYPE_SOURCES, events.get(2).type());
        assertTrue(events.get(2).sources().isEmpty());
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(3).type());
        assertEquals("你好世界", events.get(3).answer());
        assertTrue(events.stream().noneMatch(e -> ChatStreamEvent.TYPE_ERROR.equals(e.type())));

        // 用户消息与助手消息都按原文落库：logContent=false 只影响账本，不能把聊天记录清空
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        ChatMessage userMessage = savedMessages.getAllValues().get(0);
        ChatMessage assistantMessage = savedMessages.getAllValues().get(1);
        assertEquals(ChatMessage.ROLE_USER, userMessage.getRole());
        assertEquals("这个商品怎么样", userMessage.getContent());
        assertEquals(PRODUCT_ID, userMessage.getProductId());
        assertEquals(ChatMessage.ROLE_ASSISTANT, assistantMessage.getRole());
        assertEquals("你好世界", assistantMessage.getContent());
        assertEquals(PRODUCT_ID, assistantMessage.getProductId());
        assertNotNull(assistantMessage.getSources(), "来源列要有值（阶段 A 为 []），不能为 null");

        // 账本：开流前 RUNNING 一条，结束时 SUCCESS 结算一次，正文默认不落
        verify(ledger).save(any(AiCallRecord.class));
        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertEquals("mock", settlement.getValue().providerCode());
        assertEquals(10, settlement.getValue().promptTokens());
        assertEquals(2, settlement.getValue().completionTokens());
        assertNull(settlement.getValue().responseContent(), "默认不记正文");

        // 轮数用原子自增（不传绝对值）
        verify(conversations).touchAfterMessage(CONVERSATION_ID, USER);
    }

    @Test
    @DisplayName("首 token 后断流：账本记部分成功、保留半截回答")
    void streamInterruptedAfterFirstTokenSettlesPartial() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        ChatGateway failing = new ChatGateway() {
            @Override
            public ChatResult chat(AiProviderConfig c, ChatRequest r) {
                throw new IllegalStateException("测试不用同步调用");
            }

            @Override
            public void chatStream(AiProviderConfig c, ChatRequest r, Consumer<StreamChunk> onChunk) {
                onChunk.accept(StreamChunk.text("半截"));
                throw new IllegalStateException("断流");
            }

            @Override
            public ChatResult ping(AiProviderConfig c) {
                throw new IllegalStateException("测试不用探测");
            }
        };
        AiChatApplicationService service = service(conversations, messages, ledger, failing);

        assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问点什么", null), event -> { }));

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_PARTIAL, settlement.getValue().status());

        // 用户消息 + 半截助手消息：用户看到的半截在历史里对得上
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        assertEquals("半截", savedMessages.getAllValues().get(1).getContent());
    }

    @Test
    @DisplayName("多轮：上一轮问答拼进模型上下文")
    void promptCarriesPreviousMessages() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecent(CONVERSATION_ID, 10)).thenReturn(List.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, "这个商品多少钱", null),
                ChatMessage.assistantMessage(CONVERSATION_ID, USER, "以页面价格为准", null,
                        "[]", 10, 5, 100L, "req-1")));

        ChatGateway gateway = mock(ChatGateway.class);
        org.mockito.Mockito.doAnswer(invocation -> {
            Consumer<StreamChunk> onChunk = invocation.getArgument(2);
            onChunk.accept(StreamChunk.text("有黑色和白色"));
            return null;
        }).when(gateway).chatStream(any(), any(), any());
        AiChatApplicationService service = service(conversations, messages,
                mock(AiCallRecordRepository.class), gateway);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "有别的颜色吗", null), event -> { });

        ArgumentCaptor<ChatRequest> captured = ArgumentCaptor.forClass(ChatRequest.class);
        verify(gateway).chatStream(any(), captured.capture(), any());
        String prompt = captured.getValue().prompt();
        assertTrue(prompt.contains("这个商品多少钱"), "上一轮提问要进上下文");
        assertTrue(prompt.contains("以页面价格为准"), "上一轮回答要进上下文");
        assertTrue(prompt.contains("有别的颜色吗"), "本轮提问要在最后");
    }

    // ==================== 辅助 ====================

    private Conversation conversation(Long userId, int turnCount) {
        return new Conversation(CONVERSATION_ID, userId, "会话", Conversation.STATUS_ACTIVE, turnCount,
                null, LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now());
    }

    private ChatSendRequest sendRequest(Long conversationId, String text, Long productId) {
        ChatSendRequest request = new ChatSendRequest();
        request.setConversationId(conversationId);
        request.setText(text);
        request.setProductId(productId);
        return request;
    }

    /** 假网关：按顺序吐出给定文本片段，末块带 usage */
    private ChatGateway streamGateway(String... texts) {
        return new ChatGateway() {
            @Override
            public ChatResult chat(AiProviderConfig c, ChatRequest r) {
                throw new IllegalStateException("测试不用同步调用");
            }

            @Override
            public void chatStream(AiProviderConfig c, ChatRequest r, Consumer<StreamChunk> onChunk) {
                for (String text : texts) {
                    onChunk.accept(StreamChunk.text(text));
                }
                onChunk.accept(StreamChunk.usage("", 10, texts.length));
            }

            @Override
            public ChatResult ping(AiProviderConfig c) {
                throw new IllegalStateException("测试不用探测");
            }
        };
    }

    private AiChatApplicationService service(ConversationRepository conversations, ChatMessageRepository messages,
                                             AiCallRecordRepository ledger, ChatGateway gateway) {
        AiChatApplicationService service = new AiChatApplicationService();
        ReflectionTestUtils.setField(service, "conversationRepository", conversations);
        ReflectionTestUtils.setField(service, "chatMessageRepository", messages);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "turnLimit", 20);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);

        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require(any())).thenReturn(config());
        ReflectionTestUtils.setField(service, "providerCatalog", providers);

        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        when(routes.find(any())).thenReturn(null);
        ReflectionTestUtils.setField(service, "sceneRouteCatalog", routes);

        ReflectionTestUtils.setField(service, "chatGateway", gateway);
        return service;
    }

    private AiProviderConfig config() {
        return AiProviderConfig.restore("mock", "Mock", "https://example.com/v1", "base-model",
                "sk-1234567890", true, true, 30_000, 2, 150, 600, 1L);
    }
}
