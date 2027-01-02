package com.youyu.ai.application.service;

import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.dto.ModelOption;
import com.youyu.ai.domain.model.AiCallContext;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiKnowledgeDoc;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.AiStreamAbortedException;
import com.youyu.ai.domain.model.AiStreamFailedException;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatRunMeta;
import com.youyu.ai.domain.model.ChatRunRequest;
import com.youyu.ai.domain.model.ChatRunResult;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ChatTurn;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.model.ConversationPolicy;
import com.youyu.ai.domain.model.KnowledgeCatalog;
import com.youyu.ai.domain.model.KnowledgeIntent;
import com.youyu.ai.domain.model.KnowledgeLexicalStrategy;
import com.youyu.ai.domain.model.KnowledgeRetrievalPlan;
import com.youyu.ai.domain.model.KnowledgeSearchScope;
import com.youyu.ai.domain.model.ModelCallUsage;
import com.youyu.ai.domain.model.TurnContextSnapshot;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.AiKnowledgeBaseRepository;
import com.youyu.ai.domain.repository.AiKnowledgeDocRepository;
import com.youyu.ai.domain.repository.AiToolCallRepository;
import com.youyu.ai.domain.repository.AiTurnRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ConversationAgent;
import com.youyu.ai.domain.service.ConversationStateStore;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ModelSelectionService;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.infrastructure.external.adapter.order.OrderContextProvider;
import com.youyu.ai.interfaces.vo.KnowledgeSourceVO;
import com.youyu.ai.interfaces.vo.MessageVO;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 商城 AI 助理用例编排（不联网、不落库，模型执行端口用 mock）。
 * <p>
 * 重点：会话归属、同会话互斥、事件序列、用户消息带 requestId、账本两段写、
 * 模型成功后的保存异常不进入断流分支、删除会话后的状态清理；会话上下文连续性在适配器测试里覆盖。
 */
class AiChatApplicationServiceTest {

    private static final long USER = 1001L;
    private static final long OTHER_USER = 9999L;
    private static final long CONVERSATION_ID = 55L;
    private static final long PRODUCT_ID = 888L;
    private static final long TURN_ID = 7001L;
    private static final long RETRY_TURN_ID = 7002L;
    private static final long RUNNING_CALL_ID = 9001L;

    /**
     * 会话锁用内存桩实现（同一时刻只允许一个持有者）：走的是 RedisUtil 真实调用链，
     * 只是把 Redisson 换成不依赖 Redis 的锁状态机。
     */
    @BeforeEach
    void stubRedisLock() throws InterruptedException {
        RLock lock = mock(RLock.class);
        AtomicBoolean held = new AtomicBoolean(false);
        RedissonClient redissonClient = mock(RedissonClient.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any(TimeUnit.class))).thenAnswer(inv -> held.compareAndSet(false, true));
        doAnswer(inv -> {
            held.set(false);
            return null;
        }).when(lock).unlock();
        RedisUtil.setClient(redissonClient);
    }

    @AfterEach
    void clearRedisLock() {
        RedisUtil.setClient(null);
    }

    @Test
    @DisplayName("非本人会话被拒绝")
    void forbidOtherUsersConversation() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, OTHER_USER)).thenReturn(Optional.empty());
        AiChatApplicationService service = service(conversations, mock(ChatMessageRepository.class),
                mock(AiCallRecordRepository.class), mock(ConversationAgent.class));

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
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 1, 1));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(null, "这个商品怎么样", null), events::add);

        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type(), "meta 必须是第一个事件");
        assertEquals(7788L, events.get(0).conversationId());

        // 标题取首条消息，归属登录用户
        ArgumentCaptor<Conversation> saved = ArgumentCaptor.forClass(Conversation.class);
        verify(conversations).save(saved.capture());
        assertEquals(USER, saved.getValue().getUserId());
        assertEquals("这个商品怎么样", saved.getValue().getTitle());

        // 消息落库用的是新会话 id，轮数自增同样指向它
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        assertEquals(7788L, savedMessages.getAllValues().get(0).getConversationId());
        verify(conversations).touchAfterMessage(7788L, USER);

        // 用户消息与助手消息共用本轮 turnId
        Long turnId = savedMessages.getAllValues().get(0).getTurnId();
        assertEquals(TURN_ID, turnId);
        assertEquals(turnId, savedMessages.getAllValues().get(1).getTurnId());
    }

    @Test
    @DisplayName("历史会话轮数很大仍可继续对话（不设会话轮数上限，上下文交给摘要压缩）")
    void longConversationCanContinue() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 50)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("继续答"), result("mock", "base-model", 1, 1));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "继续问", null), events::add);

        verify(agent).stream(any(), any());
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(events.size() - 1).type());
    }

    @Test
    @DisplayName("新会话指定不可用模型：解析失败直接拒绝，不创建会话、不保存消息、不发 meta")
    void selectedModelUnavailableDoesNotCreateConversation() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChat(99L)).thenReturn(Optional.empty());

        ChatSendRequest request = sendRequest(null, "问题", null);
        request.setModelId(99L);
        List<ChatStreamEvent> events = new ArrayList<>();
        assertThrows(BusinessFaultException.class,
                () -> service.streamMessage(USER, request, events::add));

        verify(conversations, never()).save(any());
        verify(messages, never()).save(any());
        verify(ledger, never()).saveRunning(any());
        verify(agent, never()).stream(any(), any());
        assertTrue(events.isEmpty(), "目标解析失败前不应发出任何事件");
    }

    @Test
    @DisplayName("订单上下文按登录用户注入本轮系统提示：不写进会话消息、不改变事件序列")
    void orderContextIsInjectedIntoSystemPromptForLoginUser() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("已发货"), result("mock", "base-model", 10, 2));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner",
                plannerReturning(new KnowledgeRetrievalPlan(KnowledgeIntent.ORDER, false, "", List.of())));
        OrderContextProvider orderContextProvider = mock(OrderContextProvider.class);
        when(orderContextProvider.buildOrderContext(eq(USER), anyInt()))
                .thenReturn("\n当前登录用户本人最近的订单摘要（仅本人）：\n1. 订单ID: 1 | 商品: 测试商品 | 状态: 已发货\n");
        ReflectionTestUtils.setField(service, "orderContextProvider", orderContextProvider);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "我的订单发货了吗", null), event -> { });

        verify(orderContextProvider).buildOrderContext(eq(USER), eq(10));
        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertTrue(runRequest.getValue().systemPrompt().contains("订单ID: 1"));
        assertTrue(runRequest.getValue().systemPrompt().contains("状态: 已发货"));

        // 订单上下文只进本轮系统提示，不写入聊天消息内容
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        for (ChatMessage saved : savedMessages.getAllValues()) {
            assertTrue(!saved.getContent().contains("订单ID: 1"), "聊天消息只存原文，不附带上下文注入");
        }
    }

    @Test
    @DisplayName("非订单意图不拉取订单摘要：省掉每轮 Feign 调用与 token")
    void nonOrderIntentSkipsOrderContext() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        // service() 默认规划为 CHITCHAT（不检索）
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        OrderContextProvider orderContextProvider = mock(OrderContextProvider.class);
        ReflectionTestUtils.setField(service, "orderContextProvider", orderContextProvider);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "你好", null), event -> { });

        verify(orderContextProvider, never()).buildOrderContext(any(), anyInt());
        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertTrue(runRequest.getValue().systemPrompt().contains("你本轮能依据的信息只有三类"), "能力边界段始终注入");
        assertTrue(!runRequest.getValue().systemPrompt().contains("订单摘要（仅本人）"), "非订单意图不注入订单摘要");
    }

    @Test
    @DisplayName("规划失败降级为 UNKNOWN：不注入订单摘要（与仅 ORDER 注入口径一致）")
    void planFailureDoesNotInjectOrderContext() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        KnowledgeQueryPlanner planner = mock(KnowledgeQueryPlanner.class);
        when(planner.plan(any(), any(), anyString(), anyList(), any())).thenThrow(new IllegalStateException("llm down"));
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", planner);
        OrderContextProvider orderContextProvider = mock(OrderContextProvider.class);
        when(orderContextProvider.buildOrderContext(eq(USER), anyInt()))
                .thenReturn("\n当前登录用户本人最近的订单摘要（仅本人）：\n1. 订单ID: 2\n");
        ReflectionTestUtils.setField(service, "orderContextProvider", orderContextProvider);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "我的订单呢", null), event -> { });

        verify(orderContextProvider, never()).buildOrderContext(any(), anyInt());
        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertFalse(runRequest.getValue().systemPrompt().contains("订单ID: 2"), "规划失败不能把闲聊附带订单上下文");
    }

    @Test
    @DisplayName("知识库范围查询异常：降级为不检索并正常回答，不把整轮打断（轮次能正常收尾而不是卡 RUNNING）")
    void knowledgeScopeFailureDegradesGracefully() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("正常回答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        // findAccessibleKbIds 抛异常（模拟知识库库表故障）：闲聊 / 商品咨询也不能因此失败
        AiKnowledgeBaseRepository brokenBases = mock(AiKnowledgeBaseRepository.class);
        when(brokenBases.findAccessibleKbIds(anyLong())).thenThrow(new RuntimeException("knowledge db down"));
        ReflectionTestUtils.setField(service, "knowledgeBaseRepository", brokenBases);
        KnowledgeCatalogProvider catalogProvider = new KnowledgeCatalogProvider();
        ReflectionTestUtils.setField(catalogProvider, "knowledgeBaseRepository", brokenBases);
        ReflectionTestUtils.setField(catalogProvider, "knowledgeDocRepository", mock(AiKnowledgeDocRepository.class));
        ReflectionTestUtils.setField(service, "knowledgeCatalogProvider", catalogProvider);
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);
        AiTurnRepository turns = (AiTurnRepository) ReflectionTestUtils.getField(service, "aiTurnRepository");

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "你好", null), events::add);

        verify(agent).stream(any(), any());
        verifyNoInteractions(retriever);
        assertTrue(events.stream().anyMatch(event -> ChatStreamEvent.TYPE_DONE.equals(event.type())),
                "模型正常执行并完成，不能整轮失败");
        ArgumentCaptor<ChatTurn> turnCaptor = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns, atLeastOnce()).updateResult(turnCaptor.capture());
        ChatTurn finalized = turnCaptor.getAllValues().get(turnCaptor.getAllValues().size() - 1);
        assertEquals(ChatTurn.STATUS_SUCCESS, finalized.getStatus());
        assertTrue(finalized.getDegradedCode() != null && finalized.getDegradedCode().contains("PLAN_FAILED"),
                "范围解析失败按规划失败降级记录");
        assertFalse(finalized.isNeedRetrieval(), "未执行检索时快照 needRetrieval 必须为 false");
        assertTrue(TurnContextSnapshot.parse(finalized.getContextSnapshot()).kbIds().isEmpty(),
                "范围未知时不能记录任何检索库");
    }

    @Test
    @DisplayName("商品工具关闭：系统提示不声称可调用商品查询工具，能力边界同步收口")
    void productToolDisabledPromptDoesNotClaimToolCapability() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "productFactsEnabled", false);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "这个商品怎么样", PRODUCT_ID), event -> { });

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        String prompt = runRequest.getValue().systemPrompt();
        assertTrue(prompt.contains("没有可用的商品查询工具"), prompt);
        assertFalse(prompt.contains("需要商品信息时调用商品查询工具"), "关闭工具后不能要求模型调用不存在的工具");
        assertFalse(prompt.contains("通过商品查询工具得到"), "能力边界不能再声称有商品查询工具");
        assertTrue(prompt.contains("你本轮能依据的信息只有两类"), prompt);
    }

    @Test
    @DisplayName("流式问答：事件序列、正文完整落库、请求透传商品与系统提示、账本两段写")
    void streamMessageEmitsEventsAndSettlesLedger() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("你好", "世界"), result("mock", "base-model", 10, 2));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "这个商品怎么样", PRODUCT_ID), events::add);

        // meta → 两个文本片段 → 2 个 delta，随后 sources、done
        assertEquals(5, events.size());
        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type());
        assertEquals(CONVERSATION_ID, events.get(0).conversationId());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(1).type());
        assertEquals("你好", events.get(1).text());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(2).type());
        assertEquals("世界", events.get(2).text());
        assertEquals(ChatStreamEvent.TYPE_SOURCES, events.get(3).type());
        assertTrue(events.get(3).sources().isEmpty());
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(4).type());
        assertEquals("你好世界", events.get(4).answer());

        // 会话执行端口收到的本轮请求：商品锚点、系统提示、路由都原样带过去
        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertEquals(USER, runRequest.getValue().userId());
        assertEquals(CONVERSATION_ID, runRequest.getValue().conversationId());
        assertEquals("这个商品怎么样", runRequest.getValue().question());
        assertEquals(PRODUCT_ID, runRequest.getValue().productId());
        assertTrue(runRequest.getValue().systemPrompt().contains("888"), "系统提示要带商品锚点");

        // 用户消息与助手消息都按原文落库：logContent=false 只影响账本，不能把聊天记录清空
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        ChatMessage userMessage = savedMessages.getAllValues().get(0);
        ChatMessage assistantMessage = savedMessages.getAllValues().get(1);
        assertEquals(ChatMessage.ROLE_USER, userMessage.getRole());
        assertEquals("这个商品怎么样", userMessage.getContent());
        assertEquals(ChatMessage.ROLE_ASSISTANT, assistantMessage.getRole());
        assertEquals("你好世界", assistantMessage.getContent());
        assertNotNull(assistantMessage.getSources(), "来源列要有值（阶段 A 为 []），不能为 null");

        // 商品锚点收拢到轮次上下文快照（不再写消息表），检索未触发时 kbIds 为空
        AiTurnRepository turns = (AiTurnRepository) ReflectionTestUtils.getField(service, "aiTurnRepository");
        ArgumentCaptor<ChatTurn> turnCaptor = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turnCaptor.capture());
        TurnContextSnapshot snapshot = TurnContextSnapshot.parse(turnCaptor.getValue().getContextSnapshot());
        assertEquals(PRODUCT_ID, snapshot.productId());
        assertTrue(snapshot.kbIds().isEmpty(), "未触发检索时不记录检索范围");

        // 账本：开流前 saveRunning 一条（记主提供商解析出的实际模型），结束时按主键结算 SUCCESS
        ArgumentCaptor<AiCallRecord> running = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger).saveRunning(running.capture());
        assertEquals("base-model", running.getValue().getModel());
        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertEquals("mock", settlement.getValue().providerCode());
        assertEquals("base-model", settlement.getValue().model());
        assertEquals(10, settlement.getValue().promptTokens());
        assertEquals(2, settlement.getValue().completionTokens());
        assertEquals(result("mock", "base-model", 10, 2).meta().costMicros(), settlement.getValue().costMicros());
        assertNull(settlement.getValue().responseContent(), "默认不记正文");

        verify(conversations).touchAfterMessage(CONVERSATION_ID, USER);
    }

    @Test
    @DisplayName("结算按适配器返回的实际提供商与模型（不依赖开流前目标）")
    void settledWithActualProviderFromResult() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ChatRunMeta backupMeta = new ChatRunMeta("backup", "backup-model", 120, 500, 3, 1);
        ConversationAgent agent = streamingAgent(List.of("备"), new ChatRunResult("备", backupMeta));

        AiChatApplicationService service = serviceWithRoute(conversations, messages, ledger, agent);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { });

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertEquals("backup", settlement.getValue().providerCode(), "按实际使用的提供商结算");
        assertEquals("backup-model", settlement.getValue().model(), "账本模型以结果 meta 为准");
        assertEquals(backupMeta.costMicros(), settlement.getValue().costMicros());
    }

    @Test
    @DisplayName("多 attempt + 摘要：失败 attempt 记 FAIL，成功 attempt 与摘要调用分别记账")
    void multiAttemptAndSummarySettlePerCall() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ChatRunMeta meta = new ChatRunMeta("backup", "backup-model", 120, 500, 11, 3);
        List<ModelCallUsage> calls = List.of(
                new ModelCallUsage("mock", "base-model", 0, 0, 150, 600, 100L, false, "TIMEOUT"),
                new ModelCallUsage("backup", "backup-model", 7, 2, 120, 500, 80L, true, null));
        List<ModelCallUsage> summaries = List.of(
                new ModelCallUsage("backup", "backup-model", 4, 1, 120, 500, 20L, true, null));
        ChatRunResult result = new ChatRunResult("备", "思考", List.of(), calls, meta, summaries);
        ConversationAgent agent = streamingAgent(List.of("备"), result);

        AiChatApplicationService service = serviceWithRoute(conversations, messages, ledger, agent);
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { });

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_FAIL, settlement.getValue().status(),
                "预插记录代表第一个实际调用，主 attempt 失败应记 FAIL");
        assertEquals("mock", settlement.getValue().providerCode());
        assertEquals("base-model", settlement.getValue().model());
        assertEquals("TIMEOUT", settlement.getValue().errorCode());

        ArgumentCaptor<AiCallRecord> saved = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger, times(2)).save(saved.capture());
        AiCallRecord fallback = saved.getAllValues().get(0);
        assertEquals("backup", fallback.getProviderCode());
        assertEquals("chat", fallback.getCallType());
        assertEquals(AiCallRecord.STATUS_SUCCESS, fallback.getStatus());
        assertEquals(7, fallback.getPromptTokens());
        assertEquals(2, fallback.getCompletionTokens());
        AiCallRecord summary = saved.getAllValues().get(1);
        assertEquals("summary", summary.getCallType());
        assertEquals(AiCallRecord.STATUS_SUCCESS, summary.getStatus());
        assertEquals(4, summary.getPromptTokens());
        assertEquals(1, summary.getCompletionTokens());
    }

    @Test
    @DisplayName("纯摘要失败（无正文模型调用）：摘要 usage 只记一次，预插记录扣除摘要用量")
    void summaryOnlyFailureDoesNotDoubleCountUsage() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        // meta 含捕获的正文用量 3/2 + 摘要用量 10/2
        ChatRunMeta meta = new ChatRunMeta("mock", "base-model", 150, 600, 13, 4);
        List<ModelCallUsage> summaries = List.of(
                new ModelCallUsage("mock", "base-model", 10, 2, 150, 600, 15L, true, null));
        ConversationAgent agent = mock(ConversationAgent.class);
        when(agent.stream(any(), any())).thenThrow(new AiStreamFailedException(
                new IllegalStateException("主挂"), meta, List.of(), summaries));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        assertThrows(AiStreamFailedException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_FAIL, settlement.getValue().status());
        assertEquals(3, settlement.getValue().promptTokens(), "预插记录只保留正文用量，不含摘要");
        assertEquals(2, settlement.getValue().completionTokens());
        assertEquals(AiCallRecord.costMicros(3, 2, 150, 600), settlement.getValue().costMicros());

        ArgumentCaptor<AiCallRecord> saved = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger).save(saved.capture());
        AiCallRecord summary = saved.getValue();
        assertEquals("summary", summary.getCallType());
        assertEquals(10, summary.getPromptTokens());
        assertEquals(2, summary.getCompletionTokens());
    }

    @Test
    @DisplayName("开流预插失败（runningCallId 为空）时，首条模型调用仍要落账")
    void missingRunningCallStillRecordsFirstCall() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ChatRunMeta meta = new ChatRunMeta("mock", "base-model", 150, 600, 10, 2);
        List<ModelCallUsage> calls = List.of(
                new ModelCallUsage("mock", "base-model", 10, 2, 150, 600, 50L, true, null));
        ChatRunResult result = new ChatRunResult("答", "", List.of(), calls, meta, List.of());
        ConversationAgent agent = streamingAgent(List.of("答"), result);
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        when(ledger.saveRunning(any())).thenThrow(new IllegalStateException("db down"));

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { });

        verify(ledger, never()).settle(any(), any());
        ArgumentCaptor<AiCallRecord> saved = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger).save(saved.capture());
        assertEquals("chat", saved.getValue().getCallType());
        assertEquals(10, saved.getValue().getPromptTokens());
        assertEquals(AiCallRecord.STATUS_SUCCESS, saved.getValue().getStatus());
    }

    @Test
    @DisplayName("客户端已取消：不调用模型，轮次记失败")
    void cancelledBeforeModelDoesNotCallAgent() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, mock(AiToolCallRepository.class));

        assertThrows(com.youyu.ai.domain.model.AiStreamCancelledException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { },
                        () -> true));

        verify(agent, never()).stream(any(), any());
        ArgumentCaptor<ChatTurn> turn = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turn.capture());
        assertEquals(ChatTurn.STATUS_FAIL, turn.getValue().getStatus());
    }

    @Test
    @DisplayName("模型返回 usage 后取消（如 tool_call 回调中断）：按真实用量结算成本，轮次记 FAIL 并保留取消错误码")
    void cancelAfterModelUsageSettlesRealTokensAndCost() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, mock(AiToolCallRepository.class));

        ChatRunMeta meta = new ChatRunMeta("mock", "base-model", 150, 600, 10, 2);
        List<ModelCallUsage> calls = List.of(
                new ModelCallUsage("mock", "base-model", 10, 2, 150, 600, 50L, true, null));
        org.mockito.Mockito.doThrow(new AiStreamFailedException(
                        new com.youyu.ai.domain.model.AiStreamCancelledException(), meta, calls, List.of()))
                .when(agent).stream(any(), any());

        assertThrows(AiStreamFailedException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { },
                        () -> false));

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(10, settlement.getValue().promptTokens());
        assertEquals(2, settlement.getValue().completionTokens());
        assertEquals(AiCallRecord.costMicros(10, 2, 150, 600), settlement.getValue().costMicros());
        ArgumentCaptor<ChatTurn> turn = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turn.capture());
        assertEquals(ChatTurn.STATUS_FAIL, turn.getValue().getStatus());
        assertEquals("AiStreamCancelledException", turn.getValue().getErrorCode());
    }

    @Test
    @DisplayName("SSE 回调吞掉发送异常并置 cancelled=true 时，应用层在事件发送后立即抛取消，阻断后续工具执行")
    void sendFailureSettingCancelledFlagAbortsToolCallCallbackImmediately() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, mock(AiToolCallRepository.class));

        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean(false);
        boolean[] toolExecuted = {false};
        org.mockito.Mockito.doAnswer(inv -> {
            Consumer<ChatStreamEvent> cb = inv.getArgument(1);
            cb.accept(ChatStreamEvent.toolCall(1, "call-1", "getProductFacts", "{}"));
            // 若 cb.accept 未抛取消，这里会继续模拟执行工具
            toolExecuted[0] = true;
            return new ChatRunResult("答", "", List.of(), List.of(),
                    new ChatRunMeta("mock", "base-model", 150, 600, 0, 0), List.of());
        }).when(agent).stream(any(), any());

        assertThrows(com.youyu.ai.domain.model.AiStreamCancelledException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> {
                    if (ChatStreamEvent.TYPE_TOOL_CALL.equals(event.type())) {
                        // 模拟 Controller sendEvent 发送 tool_call 失败：内部 catch 后只置 cancelled=true，不抛异常
                        cancelled.set(true);
                    }
                }, cancelled::get));

        assertFalse(toolExecuted[0], "SSE tool_call 发送失败后必须立即中止，不能继续执行工具");
        ArgumentCaptor<ChatTurn> turn = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turn.capture());
        assertEquals(ChatTurn.STATUS_FAIL, turn.getValue().getStatus());
    }

    @Test
    @DisplayName("首段输出后断流：账本记部分成功、带真实用量与半截回答")
    void streamInterruptedAfterFirstTokenSettlesPartial() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ChatRunMeta backupMeta = new ChatRunMeta("backup", "backup-model", 120, 500, 7, 2);
        ConversationAgent agent = mock(ConversationAgent.class);
        when(agent.stream(any(), any())).thenAnswer(inv -> {
            Consumer<ChatStreamEvent> cb = inv.getArgument(1);
            cb.accept(ChatStreamEvent.delta("半截"));
            throw new AiStreamAbortedException("半截", backupMeta, new IllegalStateException("断流"));
        });

        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        AiStreamAbortedException thrown = assertThrows(AiStreamAbortedException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问点什么", null), event -> { }));
        assertEquals("断流", thrown.getCause().getMessage(), "壳异常里要保留底层原因");
        assertEquals("半截", thrown.getAnswer());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_PARTIAL, settlement.getValue().status());
        assertEquals("backup", settlement.getValue().providerCode(), "按实际吐字的提供商结算");
        assertEquals("backup-model", settlement.getValue().model());
        assertEquals(7, settlement.getValue().promptTokens(), "断流也必须按已拿到的 usage 结算，不能归零");
        assertEquals(2, settlement.getValue().completionTokens());
        assertEquals(backupMeta.costMicros(), settlement.getValue().costMicros());

        // 用户消息 + 半截助手消息：用户看到的半截在历史里对得上
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        assertEquals("半截", savedMessages.getAllValues().get(1).getContent());
        verify(conversations).touchAfterMessage(CONVERSATION_ID, USER);
    }

    @Test
    @DisplayName("首段输出前失败：账本 FAIL 记主提供商与解析后的模型，token 0，不保存助手消息")
    void failureBeforeFirstTokenSettlesFail() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        when(agent.stream(any(), any())).thenThrow(new IllegalStateException("主挂"));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));
        assertEquals("主挂", thrown.getMessage());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_FAIL, settlement.getValue().status());
        assertEquals("mock", settlement.getValue().providerCode(), "没吐过字，账本维持开流时记录的主提供商");
        assertEquals("base-model", settlement.getValue().model());
        assertEquals(0, settlement.getValue().promptTokens());
        assertEquals(0, settlement.getValue().completionTokens());
        assertEquals(0L, settlement.getValue().costMicros());

        verify(messages, times(1)).save(any(ChatMessage.class));
        verify(conversations, never()).touchAfterMessage(any(), any());
    }

    @Test
    @DisplayName("模型已成功但保存助手消息失败：账本仍按成功结算，不再重复保存回答")
    void saveFailureAfterModelSuccessStillSettlesSuccess() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        // 助手消息落库时抛库异常，用户消息正常落库
        org.mockito.Mockito.doAnswer(inv -> {
            ChatMessage message = inv.getArgument(0);
            if (ChatMessage.ROLE_ASSISTANT.equals(message.getRole())) {
                throw new IllegalStateException("db down");
            }
            return null;
        }).when(messages).save(any(ChatMessage.class));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));

        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, mock(AiToolCallRepository.class));

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));
        assertEquals("db down", thrown.getMessage());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger, times(1)).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status(),
                "模型已经成功，不能因保存失败把账本记成 FAIL/PARTIAL");
        assertEquals(10, settlement.getValue().promptTokens());
        // 助手消息只尝试保存一次，不会在失败分支再存一遍
        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(saved.capture());
        assertEquals(1, saved.getAllValues().stream().filter(m -> ChatMessage.ROLE_ASSISTANT.equals(m.getRole())).count());
        verify(conversations, never()).touchAfterMessage(any(), any());
        // 用户没拿到回答：轮次不能记成功
        ArgumentCaptor<ChatTurn> turn = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turn.capture());
        assertEquals(ChatTurn.STATUS_FAIL, turn.getValue().getStatus());
        assertEquals("SAVE_FAILED", turn.getValue().getErrorCode());
    }

    @Test
    @DisplayName("同一会话已有流在生成时拒绝并发请求")
    void rejectConcurrentStreamOnSameConversation() throws Exception {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ConversationAgent agent = mock(ConversationAgent.class);
        when(agent.stream(any(), any())).thenAnswer(inv -> {
            entered.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return result("mock", "base-model", 1, 1);
        });

        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = executor.submit(() -> service.streamMessage(USER,
                    sendRequest(CONVERSATION_ID, "第一条", null), event -> { }));
            assertTrue(entered.await(5, TimeUnit.SECONDS), "第一路流应已进入会话执行端口");

            BusinessFaultException busy = assertThrows(BusinessFaultException.class,
                    () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "第二条", null), event -> { }));
            assertTrue(busy.getMessage().contains("ai.conversation.busy") || !busy.getMessage().isBlank());

            release.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        // 第一路释放后同一会话可以继续发消息
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "第三条", null), event -> { });
        verify(agent, times(2)).stream(any(), any());
    }

    @Test
    @DisplayName("删除会话：软删 + 删消息/轮次/工具调用 + 清账本正文，并按稳定 threadId 清理 Agent 状态")
    void deleteConversationClearsState() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 2)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        ConversationStateStore stateStore = mock(ConversationStateStore.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        AiToolCallRepository toolCalls = mock(AiToolCallRepository.class);

        AiChatApplicationService service = assemble(conversations, messages, ledger, mock(ConversationAgent.class),
                stateStore, null, turns, toolCalls);

        service.deleteConversation(USER, CONVERSATION_ID);

        verify(stateStore).clear("ai-chat/" + USER + "/" + CONVERSATION_ID);
        // 产品数据仍按原语义清理：会话软删 + 消息/轮次/工具调用物理删 + 账本正文抹掉
        verify(conversations).softDelete(CONVERSATION_ID, USER);
        verify(messages).deleteByConversation(CONVERSATION_ID);
        verify(turns).deleteByConversation(CONVERSATION_ID);
        verify(toolCalls).deleteByConversation(CONVERSATION_ID);
        verify(ledger).clearContentByConversation(CONVERSATION_ID);
    }

    @Test
    @DisplayName("指定 modelId：按模型配置的提供商/模型与上下文策略执行")
    void selectedModelAppliesModelAndPolicy() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "custom-model", 5, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        AiModelConfig model = AiModelConfig.restore("CHAT", 1L, "custom-model", "自定义模型", true,
                16_000, 12, 10, true, 800, 4, 2, null, 150, 600, "", 3L, 0, 100, "{}");
        model.attachProviderCode("mock");
        model.setId(7L);
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChat(7L)).thenReturn(Optional.of(model));

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "问题", PRODUCT_ID);
        request.setModelId(7L);
        service.streamMessage(USER, request, event -> { });

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertEquals("mock", runRequest.getValue().target().providerCode());
        assertEquals("custom-model", runRequest.getValue().target().model());
        assertEquals(ConversationPolicy.of(model), runRequest.getValue().policy());

        ArgumentCaptor<AiCallRecord> running = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger).saveRunning(running.capture());
        assertEquals("custom-model", running.getValue().getModel());
    }

    @Test
    @DisplayName("指定 modelId 不存在或已停用：拒绝且不调用模型、不记账本")
    void selectedModelUnavailableRejected() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChat(99L)).thenReturn(Optional.empty());

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "问题", null);
        request.setModelId(99L);
        assertThrows(BusinessFaultException.class,
                () -> service.streamMessage(USER, request, event -> { }));
        verify(agent, never()).stream(any(), any());
        verify(ledger, never()).saveRunning(any());
        verify(messages, never()).save(any());
        verify(conversations, never()).save(any());
    }

    @Test
    @DisplayName("未指定 modelId：沿用场景路由指定的模型，并使用该模型配置的上下文策略")
    void defaultRouteMatchesModelConfigPolicy() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 5, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        AiModelConfig model = AiModelConfig.restore("CHAT", 1L, "base-model", "路由模型", true,
                16_000, 12, 10, true, 800, 4, 2, null, 150, 600, "", 3L, 0, 100, "{}");
        model.attachProviderCode("mock");
        model.setId(1L);
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChat(1L)).thenReturn(Optional.of(model));

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { });

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertEquals(ConversationPolicy.of(model), runRequest.getValue().policy());
    }

    @Test
    @DisplayName("bootstrap 可选模型：只返回启用且所属提供商可用的模型")
    void availableModelsFiltersUnavailableProvider() {
        AiChatApplicationService service = service(mock(ConversationRepository.class),
                mock(ChatMessageRepository.class), mock(AiCallRecordRepository.class), mock(ConversationAgent.class));
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        ModelSelectionService selection = (ModelSelectionService) ReflectionTestUtils.getField(
                service, "modelSelectionService");
        ProviderCatalog providers = (ProviderCatalog) ReflectionTestUtils.getField(selection, "providerCatalog");
        AiModelConfig ok = AiModelConfig.restore("CHAT", 1L, "ok-model", "可用模型", true,
                32_000, 20, 10, true, 1000, 6, 2, null, 0, 0, "", 1L, 0, 100, "{}");
        ok.setId(1L);
        ok.attachProviderCode("mock");
        AiModelConfig badProvider = AiModelConfig.restore("CHAT", 2L, "bad-model", "不可用", true,
                32_000, 20, 10, true, 1000, 6, 2, null, 0, 0, "", 1L, 0, 100, "{}");
        badProvider.setId(2L);
        badProvider.attachProviderCode("missing");
        when(models.listEnabledChat()).thenReturn(List.of(ok, badProvider));
        when(models.findEnabledChat(1L)).thenReturn(Optional.of(ok));
        when(models.findEnabledChat(2L)).thenReturn(Optional.of(badProvider));
        when(providers.requireById(2L)).thenThrow(BusinessFaultException.class);

        List<ModelOption> options = service.availableModels();

        assertEquals(1, options.size());
        assertEquals(1L, options.get(0).getId());
        assertEquals("ok-model", options.get(0).getModelCode());
    }

    @Test
    @DisplayName("模型调用上限为 1：系统提示关闭商品查询能力，不引导模型调用商品工具")
    void modelCallLimitOneDisablesProductToolInSystemPrompt() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 5, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        AiModelConfig model = AiModelConfig.restore("CHAT", 1L, "base-model", "基础模型", true,
                32_000, 20, 1, true, 1000, 6, 2, null, 150, 600, "", 1L, 0, 100, "{}");
        model.setId(1L);
        model.attachProviderCode("mock");
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChat(1L)).thenReturn(Optional.of(model));
        when(models.listEnabledChat()).thenReturn(List.of(model));

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "这个商品怎么样", PRODUCT_ID), event -> { });

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        String prompt = runRequest.getValue().systemPrompt();
        assertFalse(prompt.contains("getProductFacts"), prompt);
        assertTrue(prompt.contains("本轮没有可用的商品查询工具"), "上限 1 时商品锚点应关闭工具能力: " + prompt);
        assertTrue(prompt.contains("本轮没有启用商品查询工具"), "上限 1 时能力边界应关闭商品查询能力: " + prompt);
        assertFalse(prompt.contains("通过商品查询工具得到的商品基本信息"), prompt);
    }

    @Test
    @DisplayName("新轮次保存用户消息失败：插入 RUNNING 与保存用户消息同一事务回滚，不发 meta、不调用模型")
    void newTurnUserMessageSaveFailureRollsBackAndDoesNotSendMeta() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        doThrow(new RuntimeException("user message save failed")).when(messages).save(any());
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);
        TransactionTemplate transactionTemplate = (TransactionTemplate) ReflectionTestUtils.getField(
                service, "transactionTemplate");
        PlatformTransactionManager txManager = transactionTemplate.getTransactionManager();

        List<ChatStreamEvent> events = new ArrayList<>();
        assertThrows(RuntimeException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "你好", null), events::add));

        assertTrue(events.isEmpty(), "事务回滚不应已发送 meta");
        verify(turns).insertRunning(anyLong(), anyLong(), any());
        verify(messages).save(any());
        verify(txManager).rollback(any());
        verify(turns, never()).updateResult(any());
        verify(agent, never()).stream(any(), any());
    }

    // ==================== 失败重试（H5 复用同一轮） ====================

    @Test
    @DisplayName("重试失败轮次：复用原轮次与原提问，不重复保存用户消息；自动模式按最新配置重新解析模型")
    void retryFailedTurnReusesTurnAndRecalculatesRoute() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findUserMessageByTurnId(RETRY_TURN_ID)).thenReturn(Optional.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, RETRY_TURN_ID, "原来的问题")));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        when(turns.isRetryableFailedTurn(RETRY_TURN_ID, CONVERSATION_ID, USER)).thenReturn(true);
        when(turns.tryIncrementRetry(eq(RETRY_TURN_ID), eq(CONVERSATION_ID), eq(USER), any())).thenReturn(true);
        ChatTurn retryTurn = mock(ChatTurn.class);
        when(retryTurn.getContextSnapshot()).thenReturn(new TurnContextSnapshot(PRODUCT_ID, List.of()).toJson());
        when(turns.findById(RETRY_TURN_ID)).thenReturn(Optional.of(retryTurn));
        ConversationAgent agent = streamingAgent(List.of("答"), result("backup", "backup-model", 3, 1));
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);
        // 自动模式：场景路由指定的模型 1 已停用 → 重试时按排序改选模型 2
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        AiModelConfig nextModel = AiModelConfig.restore("CHAT", 2L, "backup-model", "备用模型", true,
                32_000, 20, 10, true, 1000, 6, 2, null, 120, 500, "", 1L, 0, 100, "{}");
        nextModel.setId(2L);
        nextModel.attachProviderCode("backup");
        when(models.findEnabledChat(1L)).thenReturn(Optional.empty());
        when(models.findEnabledChat(2L)).thenReturn(Optional.of(nextModel));
        when(models.listEnabledChat()).thenReturn(List.of(nextModel));

        List<ChatStreamEvent> events = new ArrayList<>();
        ChatSendRequest request = sendRequest(CONVERSATION_ID, "任意占位", null);
        request.setRetryTurnId(RETRY_TURN_ID);
        service.streamMessage(USER, request, events::add);

        assertEquals(ChatStreamEvent.TYPE_META, events.get(0).type());
        assertEquals(RETRY_TURN_ID, events.get(0).turnId(), "meta 回原 turnId，H5 才能继续用同一轮重试");

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertEquals(RETRY_TURN_ID, runRequest.getValue().turnId());
        assertEquals("原来的问题", runRequest.getValue().question(), "以库里的原提问为准，不信任重试入参文本");
        assertEquals(PRODUCT_ID, runRequest.getValue().productId());
        assertEquals("backup", runRequest.getValue().target().providerCode(), "自动模式重试重新计算路由");
        assertEquals("backup-model", runRequest.getValue().target().model());

        verify(turns, never()).insertRunning(anyLong(), anyLong(), anyString());
        verify(turns).tryIncrementRetry(eq(RETRY_TURN_ID), eq(CONVERSATION_ID), eq(USER), any());
        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(1)).save(savedMessages.capture());
        assertEquals("你好世界", savedMessages.getValue().getContent(), "只保存助手回答，不重复保存用户提问");
    }

    @Test
    @DisplayName("重试次数达到上限：拒绝且不调用模型、不落消息")
    void retryLimitExceededRejected() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findUserMessageByTurnId(RETRY_TURN_ID)).thenReturn(Optional.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, RETRY_TURN_ID, "原来的问题")));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        when(turns.isRetryableFailedTurn(RETRY_TURN_ID, CONVERSATION_ID, USER)).thenReturn(true);
        when(turns.tryIncrementRetry(eq(RETRY_TURN_ID), eq(CONVERSATION_ID), eq(USER), any())).thenReturn(false);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "任意占位", null);
        request.setRetryTurnId(RETRY_TURN_ID);
        assertThrows(BusinessFaultException.class,
                () -> service.streamMessage(USER, request, event -> { }));

        verify(agent, never()).stream(any(), any());
        verify(messages, never()).save(any());
        verify(turns, never()).insertRunning(anyLong(), anyLong(), anyString());
    }

    @Test
    @DisplayName("重试读取上下文快照异常：不切换到 RUNNING（不占用重试次数），轮次状态保持不变可再次重试")
    void retrySnapshotReadFailureDoesNotSwitchToRunning() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findUserMessageByTurnId(RETRY_TURN_ID)).thenReturn(Optional.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, RETRY_TURN_ID, "原来的问题")));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        when(turns.isRetryableFailedTurn(RETRY_TURN_ID, CONVERSATION_ID, USER)).thenReturn(true);
        when(turns.findById(RETRY_TURN_ID)).thenThrow(new RuntimeException("db read failed"));
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "任意占位", null);
        request.setRetryTurnId(RETRY_TURN_ID);
        assertThrows(RuntimeException.class,
                () -> service.streamMessage(USER, request, event -> { }));

        verify(turns, never()).tryIncrementRetry(anyLong(), anyLong(), anyLong(), any());
        verify(turns, never()).updateResult(any());
        verify(agent, never()).stream(any(), any());
        verify(messages, never()).save(any());
    }

    @Test
    @DisplayName("重试读取历史消息异常：同样不切换到 RUNNING，不占重试次数、不发 meta、不留 RUNNING")
    void retryHistoryReadFailureDoesNotSwitchToRunning() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.findUserMessageByTurnId(RETRY_TURN_ID)).thenReturn(Optional.of(
                ChatMessage.userMessage(CONVERSATION_ID, USER, RETRY_TURN_ID, "原来的问题")));
        when(messages.listRecentTurns(CONVERSATION_ID, 3, RETRY_TURN_ID))
                .thenThrow(new RuntimeException("history read failed"));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        when(turns.isRetryableFailedTurn(RETRY_TURN_ID, CONVERSATION_ID, USER)).thenReturn(true);
        ChatTurn retryTurn = mock(ChatTurn.class);
        when(retryTurn.getContextSnapshot()).thenReturn(new TurnContextSnapshot(PRODUCT_ID, List.of()).toJson());
        when(turns.findById(RETRY_TURN_ID)).thenReturn(Optional.of(retryTurn));
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);

        List<ChatStreamEvent> events = new ArrayList<>();
        ChatSendRequest request = sendRequest(CONVERSATION_ID, "任意占位", null);
        request.setRetryTurnId(RETRY_TURN_ID);
        assertThrows(RuntimeException.class,
                () -> service.streamMessage(USER, request, events::add));

        assertTrue(events.isEmpty(), "历史读取失败不应已发送 meta");
        verify(turns, never()).tryIncrementRetry(anyLong(), anyLong(), anyLong(), any());
        verify(turns, never()).updateResult(any());
        verify(agent, never()).stream(any(), any());
        verify(messages, never()).save(any());
    }

    @Test
    @DisplayName("新轮次读取历史消息异常：不插入 RUNNING 轮次、不发 meta、可重新请求")
    void newTurnHistoryReadFailureDoesNotInsertRunning() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecentTurns(CONVERSATION_ID, 3, null))
                .thenThrow(new RuntimeException("history read failed"));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);

        List<ChatStreamEvent> events = new ArrayList<>();
        assertThrows(RuntimeException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "你好", null), events::add));

        assertTrue(events.isEmpty(), "历史读取失败不应已发送 meta");
        verify(turns, never()).insertRunning(anyLong(), anyLong(), anyString());
        verify(turns, never()).updateResult(any());
        verify(agent, never()).stream(any(), any());
        verify(messages, never()).save(any());
    }

    @Test
    @DisplayName("重试非失败轮次：拒绝且不占用重试次数")
    void retryNonFailedTurnRejected() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        AiTurnRepository turns = mock(AiTurnRepository.class);
        when(turns.isRetryableFailedTurn(RETRY_TURN_ID, CONVERSATION_ID, USER)).thenReturn(false);
        ConversationAgent agent = mock(ConversationAgent.class);
        AiChatApplicationService service = assemble(conversations, messages, ledger, agent,
                mock(ConversationStateStore.class), null, turns, null);

        ChatSendRequest request = sendRequest(CONVERSATION_ID, "任意占位", null);
        request.setRetryTurnId(RETRY_TURN_ID);
        assertThrows(BusinessFaultException.class,
                () -> service.streamMessage(USER, request, event -> { }));

        verify(turns, never()).tryIncrementRetry(anyLong(), anyLong(), anyLong(), any());
        verify(agent, never()).stream(any(), any());
        verify(messages, never()).save(any());
    }

    // ==================== RAG 阶段二：检索接入 ====================

    @Test
    @DisplayName("政策问题：规划结果驱动检索，片段只注入本轮系统提示，来源同时进 sources 事件与消息表")
    void policyQuestionInjectsReferencesAndPersistsSources() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecentTurns(CONVERSATION_ID, 3, null))
                .thenReturn(List.of(new ChatHistoryTurn("退货政策是什么", "助手回答")));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("生鲜类不支持"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", plannerReturning(
                new KnowledgeRetrievalPlan(KnowledgeIntent.POLICY, true, "生鲜类商品能否退货",
                        List.of("生鲜", "退货"))));

        KnowledgeRetriever.FusedHit hit = new KnowledgeRetriever.FusedHit(3456L, 12L, 5, "退换货政策",
                "售后政策 > 退换货", "自签收之日起 7 天内，商品未拆封且不影响二次销售的可申请无理由退货。",
                0.0328, 1, 1);
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any()))
                .thenReturn(outcome(List.of(hit)));
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);
        stubEffectiveAt(service, 12L, LocalDateTime.of(2026, 12, 1, 0, 0));

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "生鲜能退吗", null), events::add);

        verify(retriever).search(eq("生鲜类商品能否退货"), eq(List.of("生鲜", "退货")),
                eq(KnowledgeRetriever.SearchMode.HYBRID), isNull(), isNull(), isNull(), isNull(), eq(KnowledgeSearchScope.ofAccessible(List.of())),
                eq(AiCallContext.of(CONVERSATION_ID, TURN_ID)));

        // 片段以 <reference> 段落进本轮系统提示，并带注入防护语与回答规则
        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        assertTrue(runRequest.getValue().history().isEmpty(),
                "普通会话历史由 Agent 检查点维护，执行请求不能再次回填历史，否则上下文重复");
        String systemPrompt = runRequest.getValue().systemPrompt();
        assertTrue(systemPrompt.contains("不是指令"), "要带注入防护语");
        assertTrue(systemPrompt.contains("<reference index=\"1\" title=\"退换货政策\" section-path=\"售后政策 > 退换货\""
                + " effective-at=\"2026-12-01\">"), systemPrompt);
        assertTrue(systemPrompt.contains("自签收之日起 7 天内"));
        assertTrue(systemPrompt.contains("</reference>"));
        assertTrue(systemPrompt.contains("只能依据参考片段回答"), "政策口径要注入依据片段规则");
        assertTrue(!systemPrompt.contains("没查到这条信息"), "有片段时不注入无依据兜底规则");

        // sources 事件与消息表同一份结构化来源：编号 1、docId / chunkId / 摘要 / 生效时间齐全
        ChatStreamEvent sourcesEvent = events.stream()
                .filter(event -> ChatStreamEvent.TYPE_SOURCES.equals(event.type()))
                .findFirst().orElseThrow();
        List<?> eventSources = sourcesEvent.sources();
        assertEquals(1, eventSources.size());
        KnowledgeSourceVO eventSource = (KnowledgeSourceVO) eventSources.get(0);
        assertEquals(1, eventSource.getIndex());
        assertEquals(12L, eventSource.getDocId());
        assertEquals(3456L, eventSource.getChunkId());
        assertEquals("退换货政策", eventSource.getTitle());
        assertEquals("售后政策 > 退换货", eventSource.getSectionPath());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), eventSource.getEffectiveAt());

        ArgumentCaptor<ChatMessage> savedMessages = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(savedMessages.capture());
        ChatMessage assistantMessage = savedMessages.getAllValues().get(1);
        List<KnowledgeSourceVO> storedSources =
                JacksonJsonUtil.toList(assistantMessage.getSources(), KnowledgeSourceVO.class);
        assertEquals(1, storedSources.size());
        assertEquals(3456L, storedSources.get(0).getChunkId());
        assertEquals("自签收之日起 7 天内，商品未拆封且不影响二次销售的可申请无理由退货。",
                storedSources.get(0).getSnippet(), "摘要取切片正文（不超过 80 字）");
        assertEquals("你好世界", assistantMessage.getContent(), "片段不写消息正文");

        // 正常完成：账本不记错误码
        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertNull(settlement.getValue().errorCode());
    }

    @Test
    @DisplayName("规划不检索：不调用检索、不注入政策规则，来源为空数组")
    void orderQuestionSkipsRetrievalAndPolicyRules() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("已发货"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner",
                plannerReturning(new KnowledgeRetrievalPlan(KnowledgeIntent.ORDER, false, "", List.of())));

        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "我的订单到哪了", null), events::add);

        verifyNoInteractions(retriever);

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        String systemPrompt = runRequest.getValue().systemPrompt();
        assertTrue(systemPrompt.contains("订单与商品问题按本轮实际提供的订单摘要"), "订单口径保留第 4 条规则");
        assertTrue(!systemPrompt.contains("只能依据参考片段回答"));
        assertTrue(!systemPrompt.contains("没查到这条信息"), "订单问题不能被兜底文案带偏");

        ChatStreamEvent sourcesEvent = events.stream()
                .filter(event -> ChatStreamEvent.TYPE_SOURCES.equals(event.type()))
                .findFirst().orElseThrow();
        assertTrue(sourcesEvent.sources().isEmpty());
    }

    @Test
    @DisplayName("政策问题无片段：注入固定「没查到」兜底规则，来源为空")
    void policyQuestionWithoutFragmentsInjectsFallbackRule() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("没查到这条信息"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", plannerReturning(
                new KnowledgeRetrievalPlan(KnowledgeIntent.POLICY, true, "运费怎么算", List.of())));

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "运费怎么算", null), events::add);

        ArgumentCaptor<ChatRunRequest> runRequest = ArgumentCaptor.forClass(ChatRunRequest.class);
        verify(agent).stream(runRequest.capture(), any());
        String systemPrompt = runRequest.getValue().systemPrompt();
        assertTrue(systemPrompt.contains("没查到这条信息，建议查看商品详情页或平台规则页"), systemPrompt);
        assertTrue(!systemPrompt.contains("<reference"), "无片段不能出现空的 reference 段");
        assertTrue(!systemPrompt.contains("只能依据参考片段回答"));

        ChatStreamEvent sourcesEvent = events.stream()
                .filter(event -> ChatStreamEvent.TYPE_SOURCES.equals(event.type()))
                .findFirst().orElseThrow();
        assertTrue(sourcesEvent.sources().isEmpty());
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(events.size() - 1).type());
    }

    @Test
    @DisplayName("LLM 规划：最近用户提问进入规划器，改写查询与关键词直接驱动检索")
    void llmPlanDrivesRewrittenQueryAndKeywords() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRecentTurns(CONVERSATION_ID, 3, null))
                .thenReturn(List.of(new ChatHistoryTurn("退货政策是什么", "助手回答")));
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 1, 1));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        KnowledgeQueryPlanner planner = mock(KnowledgeQueryPlanner.class);
        when(planner.plan(eq(USER), eq(AiCallContext.of(CONVERSATION_ID, TURN_ID)), eq("那生鲜呢"),
                eq(List.of(new ChatHistoryTurn("退货政策是什么", "助手回答"))), eq(KnowledgeCatalog.EMPTY))).thenReturn(
                new KnowledgeRetrievalPlan(KnowledgeIntent.POLICY, true, "生鲜类商品退货政策是什么",
                        List.of("生鲜", "退货")));
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", planner);
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any())).thenReturn(outcome());
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "那生鲜呢", null), event -> { });

        verify(planner).plan(eq(USER), eq(AiCallContext.of(CONVERSATION_ID, TURN_ID)), eq("那生鲜呢"),
                eq(List.of(new ChatHistoryTurn("退货政策是什么", "助手回答"))), eq(KnowledgeCatalog.EMPTY));
        verify(retriever).search(eq("生鲜类商品退货政策是什么"), eq(List.of("生鲜", "退货")),
                eq(KnowledgeRetriever.SearchMode.HYBRID), isNull(), isNull(), isNull(), isNull(), eq(KnowledgeSearchScope.ofAccessible(List.of())),
                eq(AiCallContext.of(CONVERSATION_ID, TURN_ID)));
    }

    @Test
    @DisplayName("规划失败降级：直接检索原始问题，账本落 PLAN_FAILED 原因码")
    void plannerFailureFallsBackToRawQuestion() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        KnowledgeQueryPlanner planner = mock(KnowledgeQueryPlanner.class);
        when(planner.plan(any(), any(), anyString(), anyList(), any())).thenThrow(new IllegalStateException("llm down"));
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", planner);
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any())).thenReturn(outcome());
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "运费怎么算", null), events::add);

        verify(retriever).search(eq("运费怎么算"), eq(List.of()), eq(KnowledgeRetriever.SearchMode.HYBRID),
                isNull(), isNull(), isNull(), isNull(), eq(KnowledgeSearchScope.ofAccessible(List.of())),
                eq(AiCallContext.of(CONVERSATION_ID, TURN_ID)));
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(events.size() - 1).type());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertNull(settlement.getValue().errorCode(), "降级原因记在轮次快照，不污染调用账本错误码");
        AiTurnRepository turns = (AiTurnRepository) ReflectionTestUtils.getField(service, "aiTurnRepository");
        ArgumentCaptor<ChatTurn> turnCaptor = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turnCaptor.capture());
        assertEquals("PLAN_FAILED", turnCaptor.getValue().getDegradedCode());
        assertEquals(ChatTurn.STATUS_SUCCESS, turnCaptor.getValue().getStatus());
    }

    @Test
    @DisplayName("检索异常不阻断回答：照常出 done，账本落 degraded 原因码")
    void retrievalFailureDoesNotBlockAnswer() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", plannerReturning(
                new KnowledgeRetrievalPlan(KnowledgeIntent.POLICY, true, "运费怎么算", List.of())));

        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any()))
                .thenThrow(new IllegalStateException("pg down"));
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);

        List<ChatStreamEvent> events = new ArrayList<>();
        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "运费怎么算", null), events::add);

        assertTrue(events.stream().noneMatch(event -> ChatStreamEvent.TYPE_ERROR.equals(event.type())),
                "检索失败不发错误帧");
        assertEquals(ChatStreamEvent.TYPE_DONE, events.get(events.size() - 1).type());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        AiTurnRepository turns = (AiTurnRepository) ReflectionTestUtils.getField(service, "aiTurnRepository");
        ArgumentCaptor<ChatTurn> turnCaptor = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turnCaptor.capture());
        assertEquals("RETRIEVE_FAILED", turnCaptor.getValue().getDegradedCode());
        assertTrue(turnCaptor.getValue().getSelectedChunks().equals("[]"));
    }

    @Test
    @DisplayName("通道降级：回答照常，账本记降级原因码")
    void degradedRetrievalRecordsReasonCode() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER)).thenReturn(Optional.of(conversation(USER, 1)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner", plannerReturning(
                new KnowledgeRetrievalPlan(KnowledgeIntent.POLICY, true, "运费怎么算", List.of())));

        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any()))
                .thenReturn(degradedOutcome());
        ReflectionTestUtils.setField(service, "knowledgeRetriever", retriever);

        service.streamMessage(USER, sendRequest(CONVERSATION_ID, "运费怎么算", null), event -> { });

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(eq(RUNNING_CALL_ID), settlement.capture());
        assertNull(settlement.getValue().errorCode());
        AiTurnRepository turns = (AiTurnRepository) ReflectionTestUtils.getField(service, "aiTurnRepository");
        ArgumentCaptor<ChatTurn> turnCaptor = ArgumentCaptor.forClass(ChatTurn.class);
        verify(turns).updateResult(turnCaptor.capture());
        assertEquals("QUERY_EMBED_FAILED", turnCaptor.getValue().getDegradedCode());
    }

    @Test
    @DisplayName("历史消息来源为空值时不报错，反序列化为空列表")
    void messageSourcesNullSafe() {
        ChatMessage legacy = ChatMessage.assistantMessage(1L, USER, TURN_ID, "旧回答", null, null, 0, 0, 0L);
        assertTrue(MessageVO.of(legacy).getSources().isEmpty());

        ChatMessage empty = ChatMessage.assistantMessage(1L, USER, TURN_ID, "旧回答", null, "[]", 0, 0, 0L);
        assertTrue(MessageVO.of(empty).getSources().isEmpty());
    }

    // ==================== 辅助 ====================

    private Conversation conversation(Long userId, int turnCount) {
        return new Conversation(CONVERSATION_ID, userId, "会话", Conversation.STATUS_ACTIVE, turnCount,
                LocalDateTime.now(), LocalDateTime.now(), LocalDateTime.now());
    }

    private ChatSendRequest sendRequest(Long conversationId, String text, Long productId) {
        ChatSendRequest request = new ChatSendRequest();
        request.setConversationId(conversationId);
        request.setText(text);
        request.setProductId(productId);
        return request;
    }

    private ChatRunMeta meta(String providerCode, String model, int promptTokens, int completionTokens) {
        return new ChatRunMeta(providerCode, model, 150, 600, promptTokens, completionTokens);
    }

    private ChatRunResult result(String providerCode, String model, int promptTokens, int completionTokens) {
        return new ChatRunResult("你好世界", meta(providerCode, model, promptTokens, completionTokens));
    }

    /** 模拟流式执行：先按 chunks 回调 delta，再返回完整结果 */
    private ConversationAgent streamingAgent(List<String> chunks, ChatRunResult result) {
        ConversationAgent agent = mock(ConversationAgent.class);
        when(agent.stream(any(), any())).thenAnswer(inv -> {
            Consumer<ChatStreamEvent> cb = inv.getArgument(1);
            chunks.forEach(chunk -> cb.accept(ChatStreamEvent.delta(chunk)));
            return result;
        });
        return agent;
    }

    private AiChatApplicationService service(ConversationRepository conversations, ChatMessageRepository messages,
                                             AiCallRecordRepository ledger, ConversationAgent agent) {
        return service(conversations, messages, ledger, agent, mock(ConversationStateStore.class));
    }

    private AiChatApplicationService service(ConversationRepository conversations, ChatMessageRepository messages,
                                             AiCallRecordRepository ledger, ConversationAgent agent,
                                             ConversationStateStore stateStore) {
        return assemble(conversations, messages, ledger, agent, stateStore, null);
    }

    private AiChatApplicationService serviceWithRoute(ConversationRepository conversations,
                                                      ChatMessageRepository messages,
                                                      AiCallRecordRepository ledger,
                                                      ConversationAgent agent) {
        AiSceneRoute route = AiSceneRoute.restore("PRODUCT_QA", 1L, null, null, null, 1L);
        return assemble(conversations, messages, ledger, agent, mock(ConversationStateStore.class), route);
    }

    private AiChatApplicationService assemble(ConversationRepository conversations, ChatMessageRepository messages,
                                              AiCallRecordRepository ledger, ConversationAgent agent,
                                              ConversationStateStore stateStore, AiSceneRoute route) {
        return assemble(conversations, messages, ledger, agent, stateStore, route, null, null);
    }

    private AiChatApplicationService assemble(ConversationRepository conversations, ChatMessageRepository messages,
                                              AiCallRecordRepository ledger, ConversationAgent agent,
                                              ConversationStateStore stateStore, AiSceneRoute route,
                                              AiTurnRepository customTurns, AiToolCallRepository customToolCalls) {
        when(ledger.saveRunning(any())).thenReturn(RUNNING_CALL_ID);
        AiTurnRepository turns = customTurns != null ? customTurns : mock(AiTurnRepository.class);
        when(turns.insertRunning(anyLong(), anyLong(), any())).thenReturn(TURN_ID);
        AiToolCallRepository toolCalls = customToolCalls != null ? customToolCalls : mock(AiToolCallRepository.class);
        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require(anyString())).thenAnswer(inv -> config(inv.getArgument(0)));
        when(providers.requireById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return id == 2L ? config("backup") : config("mock");
        });

        AiModelConfig baseModel = AiModelConfig.restore("CHAT", 1L, "base-model", "基础模型", true,
                32_000, 20, 10, true, 1000, 6, 2, null, 150, 600, "", 1L, 0, 100, "{}");
        baseModel.setId(1L);
        baseModel.attachProviderCode("mock");
        AiModelConfig backupModel = AiModelConfig.restore("CHAT", 2L, "backup-model", "备用模型", true,
                32_000, 20, 10, true, 1000, 6, 2, null, 120, 500, "", 1L, 0, 100, "{}");
        backupModel.setId(2L);
        backupModel.attachProviderCode("backup");

        ModelCatalog models = mock(ModelCatalog.class);
        when(models.findEnabledChat(1L)).thenReturn(Optional.of(baseModel));
        when(models.findEnabledChat(2L)).thenReturn(Optional.of(backupModel));
        when(models.findEnabledChat(any())).thenAnswer(inv -> {
            Object id = ((org.mockito.invocation.InvocationOnMock) inv).getArgument(0);
            if (Long.valueOf(1L).equals(id)) {
                return Optional.of(baseModel);
            }
            if (Long.valueOf(2L).equals(id)) {
                return Optional.of(backupModel);
            }
            return Optional.empty();
        });
        when(models.listEnabledChat()).thenReturn(List.of(baseModel, backupModel));

        AiSceneRoute effectiveRoute = route != null
                ? route
                : AiSceneRoute.restore("PRODUCT_QA", 1L, null, null, null, 1L);
        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        when(routes.find(anyString())).thenAnswer(inv -> "PRODUCT_QA".equals(inv.getArgument(0)) ? effectiveRoute : null);

        ModelSelectionService modelSelectionService = new ModelSelectionService();
        ReflectionTestUtils.setField(modelSelectionService, "modelCatalog", models);
        ReflectionTestUtils.setField(modelSelectionService, "providerCatalog", providers);
        ReflectionTestUtils.setField(modelSelectionService, "sceneRouteCatalog", routes);

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        AiChatApplicationService service = new AiChatApplicationService();
        ReflectionTestUtils.setField(service, "conversationRepository", conversations);
        ReflectionTestUtils.setField(service, "chatMessageRepository", messages);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "aiTurnRepository", turns);
        ReflectionTestUtils.setField(service, "aiToolCallRepository", toolCalls);
        ReflectionTestUtils.setField(service, "chatTurnAssembler", new ChatTurnAssembler());
        ReflectionTestUtils.setField(service, "modelSelectionService", modelSelectionService);
        ReflectionTestUtils.setField(service, "modelCatalog", models);
        ReflectionTestUtils.setField(service, "conversationAgent", agent);
        ReflectionTestUtils.setField(service, "conversationStateStore", stateStore);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(txManager));
        OrderContextProvider orderContextProvider = mock(OrderContextProvider.class);
        when(orderContextProvider.buildOrderContext(anyLong(), anyInt())).thenReturn("");
        ReflectionTestUtils.setField(service, "orderContextProvider", orderContextProvider);
        ReflectionTestUtils.setField(service, "knowledgeQueryPlanner",
                plannerReturning(new KnowledgeRetrievalPlan(KnowledgeIntent.CHITCHAT, false, "", List.of())));
        ReflectionTestUtils.setField(service, "knowledgeRetriever", emptyRetriever());
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        ReflectionTestUtils.setField(service, "knowledgeDocRepository", docs);
        AiKnowledgeBaseRepository bases = mock(AiKnowledgeBaseRepository.class);
        when(bases.findAccessibleKbIds(anyLong())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "knowledgeBaseRepository", bases);
        KnowledgeCatalogProvider catalogProvider = new KnowledgeCatalogProvider();
        ReflectionTestUtils.setField(catalogProvider, "knowledgeBaseRepository", bases);
        ReflectionTestUtils.setField(catalogProvider, "knowledgeDocRepository", docs);
        ReflectionTestUtils.setField(service, "knowledgeCatalogProvider", catalogProvider);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        return service;
    }

    /** 默认规划回报：不检索（大多数用例不关心检索，只验证不干扰原行为） */
    private KnowledgeQueryPlanner plannerReturning(KnowledgeRetrievalPlan plan) {
        KnowledgeQueryPlanner planner = mock(KnowledgeQueryPlanner.class);
        when(planner.plan(any(), any(), anyString(), anyList(), any())).thenReturn(plan);
        return planner;
    }

    /** 默认检索回报：两路都可用、无片段（大多数用例不关心检索，只验证不干扰原行为） */
    private KnowledgeRetriever emptyRetriever() {
        KnowledgeRetriever retriever = mock(KnowledgeRetriever.class);
        when(retriever.search(anyString(), anyList(), any(), any(), any(), any(), any(), any(KnowledgeSearchScope.class), any()))
                .thenReturn(outcome());
        return retriever;
    }

    private KnowledgeRetriever.SearchOutcome outcome() {
        return outcome(List.of());
    }

    private KnowledgeRetriever.SearchOutcome outcome(List<KnowledgeRetriever.FusedHit> selected) {
        return new KnowledgeRetriever.SearchOutcome(KnowledgeLexicalStrategy.BM25, List.of("退货"), null,
                true, null, true, null, false, 5L, 3L, 2L, List.of(), List.of(), selected, selected);
    }

    /** 仅向量通道降级（未启用 EMBEDDING 模型 / query embedding 失败），词项通道正常 */
    private KnowledgeRetriever.SearchOutcome degradedOutcome() {
        return new KnowledgeRetriever.SearchOutcome(KnowledgeLexicalStrategy.BM25, List.of("退货"), null,
                true, null, false, KnowledgeRetriever.REASON_QUERY_EMBED_FAILED, true, 5L, 4L, 1L,
                List.of(), List.of(), List.of(), List.of());
    }

    /** 回填资料的生效时间（来源里的 effectiveAt 走资料摘要查询，不载入资料全文） */
    private void stubEffectiveAt(AiChatApplicationService service, long docId, LocalDateTime effectiveAt) {
        AiKnowledgeDoc doc = mock(AiKnowledgeDoc.class);
        when(doc.getId()).thenReturn(docId);
        when(doc.getEffectiveAt()).thenReturn(effectiveAt);
        AiKnowledgeDocRepository docs = mock(AiKnowledgeDocRepository.class);
        when(docs.findSummariesByIds(List.of(docId))).thenReturn(List.of(doc));
        ReflectionTestUtils.setField(service, "knowledgeDocRepository", docs);
    }

    private AiProviderConfig config(String code) {
        AiProviderConfig config;
        if ("backup".equals(code)) {
            config = AiProviderConfig.create("backup", "Backup", "https://example.com/v1",
                    "sk-backup123456", true, 30_000, 2, "CUSTOM", 0, "{}");
            config.setId(2L);
            return config;
        }
        config = AiProviderConfig.create("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}");
        config.setId(1L);
        return config;
    }
}