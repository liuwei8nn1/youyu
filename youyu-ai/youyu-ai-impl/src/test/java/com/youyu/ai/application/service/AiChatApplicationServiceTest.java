package com.youyu.ai.application.service;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.ai.infrastructure.external.adapter.graph.AiStreamAbortedException;
import com.youyu.ai.infrastructure.external.adapter.graph.AssistantNode;
import com.youyu.ai.infrastructure.external.adapter.graph.ConversationGraphFactory;
import com.youyu.ai.infrastructure.external.adapter.graph.StreamSinkRegistry;
import com.youyu.ai.support.MockChatModel;
import com.youyu.common.exception.BusinessFaultException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 商城 AI 助理用例编排（不联网、不落库）。
 * <p>
 * 重点：① 会话归属校验；② 轮数上限；③ 商品上下文按消息落库；
 * ④ 消息正文不受调用日志开关影响；⑤ 事件序列；⑥ 上下文由 advisor 注入 Message；⑦ 账本两段写与降级/中断结算。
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
                mock(AiCallRecordRepository.class), new MockChatModel("ok"));

        assertThrows(BusinessFaultException.class,
                () -> service.conversationDetail(OTHER_USER, CONVERSATION_ID));
    }

    @Test
    @DisplayName("不带会话 ID 发消息：隐式创建新会话，标题取首条消息，meta 事件先回真实 id")
    void firstMessageCreatesConversationImplicitly() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.save(any())).thenReturn(7788L);
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = service(conversations, messages, ledger,
                MockChatModel.streaming(List.of("答"), 1, 1));

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(null, "这个商品怎么样", null), events::add);

        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type(), "meta 必须是第一个事件");
        assertEquals(7788L, events.get(0).conversationId());

        // 标题取首条消息（后续 TODO 换 LLM 生成），归属登录用户
        ArgumentCaptor<Conversation> saved = ArgumentCaptor.forClass(Conversation.class);
        verify(conversations).save(saved.capture());
        assertEquals(USER, saved.getValue().getUserId());
        assertEquals("这个商品怎么样", saved.getValue().getTitle());

        // 消息落库用的是新会话 id，轮数自增同样指向它
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        assertEquals(7788L, savedMessages.getAllValues().get(0).getConversationId());
        verify(conversations).touchAfterMessage(7788L, USER);
    }

    @Test
    @DisplayName("轮数达上限时拒绝续聊")
    void rejectWhenTurnLimitReached() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 20)));
        AiChatApplicationService service = service(conversations, mock(ChatMessageRepository.class),
                mock(AiCallRecordRepository.class), new MockChatModel("ok"));

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "继续问", null);
        assertThrows(BusinessFaultException.class,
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
                MockChatModel.streaming(List.of("你好", "世界"), 10, 2));

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "这个商品怎么样", PRODUCT_ID), events::add);

        // meta → 两个文本片段 → 2 个 delta，随后 sources、done
        assertEquals(5, events.size());
        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type());
        assertEquals(CONVERSATION_ID, events.get(0).conversationId());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(1).type());
        assertEquals("你好", events.get(1).text());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(2).type());
        assertEquals(ChatStreamEvent.TYPE_SOURCES, events.get(3).type());
        assertTrue(events.get(3).sources().isEmpty());
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(4).type());
        assertEquals("你好世界", events.get(4).answer());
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
    @DisplayName("首 token 后断流：账本记部分成功、带真实用量、保留半截回答")
    void streamInterruptedAfterFirstTokenSettlesPartial() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = service(conversations, messages, ledger,
                MockChatModel.streamingThenFailing(List.of("半截"), 7, 2, new IllegalStateException("断流")));

        AiStreamAbortedException thrown = assertThrows(AiStreamAbortedException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问点什么", null), event -> { }));
        assertEquals("断流", thrown.getCause().getMessage(), "壳异常里要保留底层原因");
        assertEquals("半截", thrown.getAnswer());
        assertEquals("mock", thrown.getUsedProviderCode());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_PARTIAL, settlement.getValue().status());
        assertEquals("mock", settlement.getValue().providerCode());
        assertEquals(7, settlement.getValue().promptTokens(), "断流也必须按已拿到的 usage 结算，不能归零");
        assertEquals(2, settlement.getValue().completionTokens());

        // 用户消息 + 半截助手消息：用户看到的半截在历史里对得上
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        assertEquals("半截", savedMessages.getAllValues().get(1).getContent());
    }

    @Test
    @DisplayName("主提供商首 token 前失败：切降级提供商，账本按降级后的提供商与用量结算")
    void primaryFailsBeforeFirstTokenFallsBack() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = serviceWithFallback(conversations, messages, ledger,
                MockChatModel.failing(new IllegalStateException("主挂")),
                MockChatModel.streaming(List.of("备"), 3, 1), fallbackConfig());

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), events::add);

        // meta 先行；用户只看到降级后的一次完整回答，没有两段拼接
        assertEquals(4, events.size());
        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type());
        assertEquals("备", events.get(3).answer());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertEquals("backup", settlement.getValue().providerCode(), "按实际使用的提供商结算");
        assertEquals(3, settlement.getValue().promptTokens());
        assertEquals(1, settlement.getValue().completionTokens());
        assertEquals("备", savedAssistantContent(messages));
    }

    @Test
    @DisplayName("降级提供商吐字后断流：PARTIAL 按 backup 的真实用量结算，不记成主提供商")
    void fallbackInterruptedMidStreamSettlesWithRealProvider() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = serviceWithFallback(conversations, messages, ledger,
                MockChatModel.failing(new IllegalStateException("主挂")),
                MockChatModel.streamingThenFailing(List.of("半", "截"), 7, 2,
                        new IllegalStateException("备断流")), fallbackConfig());

        assertThrows(RuntimeException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_PARTIAL, settlement.getValue().status());
        assertEquals("backup", settlement.getValue().providerCode(), "吐过字的是降级提供商，不能记成主提供商");
        assertEquals(7, settlement.getValue().promptTokens());
        assertEquals(2, settlement.getValue().completionTokens());
        assertEquals("半截", savedAssistantContent(messages));
    }

    @Test
    @DisplayName("降级提供商也失败：抛降级的异常，账本 FAIL 记主提供商")
    void fallbackFailureSurfacesAndLedgerRecordsFail() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = serviceWithFallback(conversations, messages, ledger,
                MockChatModel.failing(new IllegalStateException("主挂")),
                MockChatModel.failing(new IllegalStateException("备挂")), fallbackConfig());

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));
        assertEquals("备挂", thrown.getMessage(), "降级也失败时抛的是降级这次的真实异常");

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_FAIL, settlement.getValue().status());
        assertEquals("mock", settlement.getValue().providerCode(), "没吐过字，账本维持开流时记录的主提供商");
        assertEquals(0, settlement.getValue().promptTokens());
    }

    @Test
    @DisplayName("降级提供商不可用：抛主提供商的原始异常，不降级")
    void unavailableFallbackRethrowsPrimaryFailure() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = serviceWithFallback(conversations, messages, ledger,
                MockChatModel.failing(new IllegalStateException("主挂")),
                MockChatModel.streaming(List.of("备"), 3, 1), null);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));
        assertEquals("主挂", thrown.getMessage(), "降级提供商解析失败时回抛主异常");
        assertEquals("mock", savedAssistantSettleProvider(ledger));
    }

    @Test
    @DisplayName("多轮：历史以 user/assistant 消息进图 state，system 在最前、本轮提问在最后")
    void historyIsInjectedAsMessages() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecent(CONVERSATION_ID, 10)).thenReturn(List.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, "这个商品多少钱", null),
                ChatMessage.assistantMessage(CONVERSATION_ID, USER, "以页面价格为准", null,
                        "[]", 10, 5, 100L, "req-1")));

        MockChatModel model = new MockChatModel("有黑色和白色");
        AiChatApplicationService service = service(conversations, messages,
                mock(AiCallRecordRepository.class), model);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "有别的颜色吗", null), event -> { });

        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(4, instructions.size());
        assertTrue(instructions.get(0) instanceof SystemMessage, "system 必须在最前");
        assertEquals("这个商品多少钱", instructions.get(1).getText());
        assertEquals("以页面价格为准", instructions.get(2).getText());
        assertEquals("有别的颜色吗", instructions.get(3).getText(), "本轮提问在最后");
    }

    @Test
    @DisplayName("先读历史再落库本轮提问，Prompt 里这条只出现一次")
    void currentQuestionIsNotInjectedTwice() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        // 库里只有上一轮（本轮还没落库），历史读取必须发生在本轮落库之前
        when(messages.listRecent(CONVERSATION_ID, 10)).thenReturn(List.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, "上一轮提问", null),
                ChatMessage.assistantMessage(CONVERSATION_ID, USER, "上一轮回答", null,
                        "[]", 10, 5, 100L, "req-1")));

        MockChatModel model = new MockChatModel("回答");
        AiChatApplicationService service = service(conversations, messages,
                mock(AiCallRecordRepository.class), model);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "本轮提问", null), event -> { });

        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(4, instructions.size(), "历史 2 条 + system + 本轮提问");
        assertEquals("本轮提问", instructions.get(3).getText());
        assertEquals(1, instructions.stream().filter(m -> "本轮提问".equals(m.getText())).count());
    }

    @Test
    @DisplayName("历史从一轮中间开始时（首条是 assistant）被裁掉，上下文以用户提问起头")
    void historyWindowStartsAtUserMessage() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 2)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecent(CONVERSATION_ID, 10)).thenReturn(List.of(
                ChatMessage.assistantMessage(CONVERSATION_ID, USER, "被截断的回答尾部", null,
                        "[]", 5, 5, 50L, "req-0"),
                ChatMessage.userMessage(CONVERSATION_ID, USER, "上一轮提问", null),
                ChatMessage.assistantMessage(CONVERSATION_ID, USER, "上一轮回答", null,
                        "[]", 10, 5, 100L, "req-1")));

        MockChatModel model = new MockChatModel("回答");
        AiChatApplicationService service = service(conversations, messages,
                mock(AiCallRecordRepository.class), model);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "本轮提问", null), event -> { });

        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(4, instructions.size(), "丢掉孤立 assistant 后：system + 2 条历史 + 本轮");
        assertEquals("上一轮提问", instructions.get(1).getText());
    }

    @Test
    @DisplayName("删除会话时释放该会话每次运行的检查点")
    void deleteConversationReleasesCheckpoints() throws Exception {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 2)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRequestIds(CONVERSATION_ID)).thenReturn(List.of("req-1", "req-2"));

        BaseCheckpointSaver saver = spy(new MemorySaver());
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiChatApplicationService service = service(conversations, messages,
                ledger, new MockChatModel("ok"), saver);

        service.deleteConversation(USER, CONVERSATION_ID);

        ArgumentCaptor<RunnableConfig> configs = ArgumentCaptor.forClass(RunnableConfig.class);
        verify(saver, times(2)).release(configs.capture());
        assertEquals(List.of("ai-chat:req-1", "ai-chat:req-2"),
                configs.getAllValues().stream().map(c -> c.threadId().orElse("")).toList());

        // 产品数据仍按原语义清理：会话软删 + 消息物理删 + 账本正文抹掉
        verify(conversations).softDelete(CONVERSATION_ID, USER);
        verify(messages).deleteByConversation(CONVERSATION_ID);
        verify(ledger).clearContent(List.of("req-1", "req-2"));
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

    private AiChatApplicationService service(ConversationRepository conversations, ChatMessageRepository messages,
                                             AiCallRecordRepository ledger, MockChatModel model) {
        return service(conversations, messages, ledger, model, new MemorySaver());
    }

    private AiChatApplicationService service(ConversationRepository conversations, ChatMessageRepository messages,
                                             AiCallRecordRepository ledger, MockChatModel model,
                                             BaseCheckpointSaver saver) {
        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenReturn(ChatClient.create(model));

        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require(any())).thenReturn(config());

        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        when(routes.find(any())).thenReturn(null);
        return assemble(conversations, messages, ledger, registry, providers, routes, saver);
    }

    /**
     * 带「主 → 降级」链路的装配：primary 固定编码 mock，降级编码 backup；
     * {@code fallbackConfig} 传 null 模拟降级提供商解析失败。
     */
    private AiChatApplicationService serviceWithFallback(ConversationRepository conversations,
                                                         ChatMessageRepository messages,
                                                         AiCallRecordRepository ledger,
                                                         MockChatModel primaryModel,
                                                         MockChatModel fallbackModel,
                                                         AiProviderConfig fallbackConfig) {
        AiProviderConfig primary = config();
        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenAnswer(inv -> {
            AiProviderConfig target = inv.getArgument(0);
            return ChatClient.create("backup".equals(target.getProviderCode()) ? fallbackModel : primaryModel);
        });

        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require("mock")).thenReturn(primary);
        if (fallbackConfig != null) {
            when(providers.require("backup")).thenReturn(fallbackConfig);
        } else {
            when(providers.require("backup")).thenThrow(new IllegalStateException("backup missing"));
        }

        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        when(routes.find(any())).thenReturn(AiSceneRoute.restore("PRODUCT_QA", "mock", "backup",
                null, null, null, null, 1L));
        return assemble(conversations, messages, ledger, registry, providers, routes, new MemorySaver());
    }

    /** 图与节点是真实对象：测的是「编排 + 图执行」整条链路，只把模型与仓储换成 mock */
    private AiChatApplicationService assemble(ConversationRepository conversations, ChatMessageRepository messages,
                                              AiCallRecordRepository ledger, AiChatClientRegistry registry,
                                              ProviderCatalog providers, SceneRouteCatalog routes,
                                              BaseCheckpointSaver saver) {
        StreamSinkRegistry sinks = new StreamSinkRegistry();

        AssistantNode assistantNode = new AssistantNode();
        ReflectionTestUtils.setField(assistantNode, "providerCatalog", providers);
        ReflectionTestUtils.setField(assistantNode, "chatClientRegistry", registry);
        ReflectionTestUtils.setField(assistantNode, "streamSinkRegistry", sinks);

        ConversationGraphFactory graphFactory = new ConversationGraphFactory();
        ReflectionTestUtils.setField(graphFactory, "assistantNode", assistantNode);
        ReflectionTestUtils.setField(graphFactory, "checkpointSaver", providerOf(saver));

        AiChatApplicationService service = new AiChatApplicationService();
        ReflectionTestUtils.setField(service, "conversationRepository", conversations);
        ReflectionTestUtils.setField(service, "chatMessageRepository", messages);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "turnLimit", 20);
        ReflectionTestUtils.setField(service, "contextMessages", 10);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        ReflectionTestUtils.setField(service, "conversationGraphFactory", graphFactory);
        ReflectionTestUtils.setField(service, "streamSinkRegistry", sinks);
        ReflectionTestUtils.setField(service, "checkpointSaver", providerOf(saver));
        ReflectionTestUtils.setField(service, "providerCatalog", providers);
        ReflectionTestUtils.setField(service, "sceneRouteCatalog", routes);
        return service;
    }

    @SuppressWarnings("unchecked")
    private <T> ObjectProvider<T> providerOf(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    private AiProviderConfig config() {
        return config("mock");
    }

    private AiProviderConfig config(String code) {
        return AiProviderConfig.restore(code, "Mock", "https://example.com/v1", "base-model",
                "sk-1234567890", true, true, 30_000, 2, 150, 600, 1L);
    }

    /** 单独给降级链路用的提供商配置（不同编码、不同单价，结算断言才区分得开） */
    private AiProviderConfig fallbackConfig() {
        return AiProviderConfig.restore("backup", "Backup", "https://example.com/v1", "backup-model",
                "sk-backup123456", true, false, 30_000, 2, 120, 500, 1L);
    }

    private String savedAssistantContent(ChatMessageRepository messages) {
        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(saved.capture());
        return saved.getAllValues().get(1).getContent();
    }

    private String savedAssistantSettleProvider(AiCallRecordRepository ledger) {
        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
        return settlement.getValue().providerCode();
    }
}
