package com.youyu.ai.application.service;

import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.AiStreamAbortedException;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatRunMeta;
import com.youyu.ai.domain.model.ChatRunRequest;
import com.youyu.ai.domain.model.ChatRunResult;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.model.ConversationPolicy;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ConversationAgent;
import com.youyu.ai.domain.service.ConversationStateStore;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.application.dto.ModelOption;
import com.youyu.ai.infrastructure.external.adapter.order.OrderContextProvider;
import com.youyu.common.exception.BusinessFaultException;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

        // 用户消息与助手消息都关联本次 requestId
        String requestId = savedMessages.getAllValues().get(0).getRequestId();
        assertNotNull(requestId);
        assertEquals(requestId, savedMessages.getAllValues().get(1).getRequestId());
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
        verify(ledger, never()).save(any());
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
        assertEquals(PRODUCT_ID, userMessage.getProductId());
        assertEquals(ChatMessage.ROLE_ASSISTANT, assistantMessage.getRole());
        assertEquals("你好世界", assistantMessage.getContent());
        assertEquals(PRODUCT_ID, assistantMessage.getProductId());
        assertNotNull(assistantMessage.getSources(), "来源列要有值（阶段 A 为 []），不能为 null");

        // 账本：开流前 RUNNING 一条（记主提供商解析出的实际模型），结束时按返回事实 SUCCESS 结算
        ArgumentCaptor<AiCallRecord> running = ArgumentCaptor.forClass(AiCallRecord.class);
        verify(ledger).save(running.capture());
        assertEquals("base-model", running.getValue().getModel());
        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger).settle(anyString(), settlement.capture());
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
    @DisplayName("降级结果按实际提供商与模型结算（由适配器返回）")
    void fallbackResultSettlesWithActualProvider() {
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
        verify(ledger).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status());
        assertEquals("backup", settlement.getValue().providerCode(), "按实际使用的提供商结算");
        assertEquals("backup-model", settlement.getValue().model(), "账本模型不能写成主提供商默认模型");
        assertEquals(backupMeta.costMicros(), settlement.getValue().costMicros());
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
        verify(ledger).settle(anyString(), settlement.capture());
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
        verify(ledger).settle(anyString(), settlement.capture());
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
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 10, 2));

        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> service.streamMessage(USER, sendRequest(CONVERSATION_ID, "问题", null), event -> { }));
        assertEquals("db down", thrown.getMessage());

        ArgumentCaptor<CallSettlement> settlement = ArgumentCaptor.forClass(CallSettlement.class);
        verify(ledger, times(1)).settle(anyString(), settlement.capture());
        assertEquals(AiCallRecord.STATUS_SUCCESS, settlement.getValue().status(),
                "模型已经成功，不能因保存失败把账本记成 FAIL/PARTIAL");
        assertEquals(10, settlement.getValue().promptTokens());
        // 助手消息只尝试保存一次，不会在失败分支再存一遍
        ArgumentCaptor<ChatMessage> saved = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messages, times(2)).save(saved.capture());
        assertEquals(1, saved.getAllValues().stream().filter(m -> ChatMessage.ROLE_ASSISTANT.equals(m.getRole())).count());
        verify(conversations, never()).touchAfterMessage(any(), any());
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
    @DisplayName("删除会话：软删 + 删消息 + 清账本正文，并按稳定 threadId 清理 Agent 状态")
    void deleteConversationClearsState() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 2)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.listRequestIds(CONVERSATION_ID)).thenReturn(List.of("req-1", "req-2"));
        ConversationStateStore stateStore = mock(ConversationStateStore.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);

        AiChatApplicationService service = service(conversations, messages, ledger,
                mock(ConversationAgent.class), stateStore);

        service.deleteConversation(USER, CONVERSATION_ID);

        verify(stateStore).clear("ai-chat/" + USER + "/" + CONVERSATION_ID);
        // 产品数据仍按原语义清理：会话软删 + 消息物理删 + 账本正文抹掉
        verify(conversations).softDelete(CONVERSATION_ID, USER);
        verify(messages).deleteByConversation(CONVERSATION_ID);
        verify(ledger).clearContent(List.of("req-1", "req-2"));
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

        AiModelConfig model = AiModelConfig.restore("CHAT", "mock", "custom-model", "自定义模型", true,
                16_000, 12, true, 800, 4, 2, null, 0, "", 3L);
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
        verify(ledger).save(running.capture());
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
        verify(ledger, never()).save(any());
        verify(messages, never()).save(any());
        verify(conversations, never()).save(any());
    }

    @Test
    @DisplayName("未指定 modelId：沿用场景路由兜底，若命中同 provider+model 的模型配置则使用其策略")
    void defaultRouteMatchesModelConfigPolicy() {
        ConversationRepository conversations = mock(ConversationRepository.class);
        when(conversations.findByIdAndUser(CONVERSATION_ID, USER))
                .thenReturn(Optional.of(conversation(USER, 0)));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        AiCallRecordRepository ledger = mock(AiCallRecordRepository.class);
        ConversationAgent agent = streamingAgent(List.of("答"), result("mock", "base-model", 5, 2));
        AiChatApplicationService service = service(conversations, messages, ledger, agent);

        AiModelConfig model = AiModelConfig.restore("CHAT", "mock", "base-model", "默认模型", true,
                16_000, 12, true, 800, 4, 2, null, 0, "", 3L);
        ModelCatalog models = (ModelCatalog) ReflectionTestUtils.getField(service, "modelCatalog");
        when(models.findEnabledChatByProviderAndModel("mock", "base-model")).thenReturn(Optional.of(model));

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
        ProviderCatalog providers = (ProviderCatalog) ReflectionTestUtils.getField(service, "providerCatalog");
        AiModelConfig ok = AiModelConfig.restore("CHAT", "mock", "ok-model", "可用模型", true,
                32_000, 20, true, 1000, 6, 2, null, 0, "", 1L);
        ok.setId(1L);
        AiModelConfig badProvider = AiModelConfig.restore("CHAT", "missing", "bad-model", "不可用", true,
                32_000, 20, true, 1000, 6, 2, null, 0, "", 1L);
        badProvider.setId(2L);
        when(models.listEnabledChat()).thenReturn(List.of(ok, badProvider));
        when(providers.require("missing")).thenThrow(new IllegalStateException("provider unavailable"));

        List<ModelOption> options = service.availableModels();

        assertEquals(1, options.size());
        assertEquals(1L, options.get(0).getId());
        assertEquals("ok-model", options.get(0).getModelCode());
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
        AiSceneRoute route = AiSceneRoute.restore("PRODUCT_QA", "mock", "backup", null, null, null, null, 1L);
        return assemble(conversations, messages, ledger, agent, mock(ConversationStateStore.class), route);
    }

    private AiChatApplicationService assemble(ConversationRepository conversations, ChatMessageRepository messages,
                                              AiCallRecordRepository ledger, ConversationAgent agent,
                                              ConversationStateStore stateStore, AiSceneRoute route) {
        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require(anyString())).thenAnswer(inv -> config(inv.getArgument(0)));

        ModelCatalog models = mock(ModelCatalog.class);
        when(models.findEnabledChat(any())).thenReturn(Optional.empty());
        when(models.findEnabledChatByProviderAndModel(anyString(), anyString())).thenReturn(Optional.empty());
        when(models.listEnabledChat()).thenReturn(List.of());

        AiSceneRoute effectiveRoute = route != null
                ? route
                : AiSceneRoute.restore("PRODUCT_QA", "mock", "backup", null, null, null, null, 1L);
        SceneRouteCatalog routes = mock(SceneRouteCatalog.class);
        when(routes.find(anyString())).thenAnswer(inv -> "PRODUCT_QA".equals(inv.getArgument(0)) ? effectiveRoute : null);

        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        AiChatApplicationService service = new AiChatApplicationService();
        ReflectionTestUtils.setField(service, "conversationRepository", conversations);
        ReflectionTestUtils.setField(service, "chatMessageRepository", messages);
        ReflectionTestUtils.setField(service, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(service, "providerCatalog", providers);
        ReflectionTestUtils.setField(service, "sceneRouteCatalog", routes);
        ReflectionTestUtils.setField(service, "modelCatalog", models);
        ReflectionTestUtils.setField(service, "conversationAgent", agent);
        ReflectionTestUtils.setField(service, "conversationStateStore", stateStore);
        ReflectionTestUtils.setField(service, "transactionTemplate", new TransactionTemplate(txManager));
        OrderContextProvider orderContextProvider = mock(OrderContextProvider.class);
        when(orderContextProvider.buildOrderContext(anyLong(), anyInt())).thenReturn("");
        ReflectionTestUtils.setField(service, "orderContextProvider", orderContextProvider);
        ReflectionTestUtils.setField(service, "logContent", false);
        ReflectionTestUtils.setField(service, "contentMaxLength", 2000);
        return service;
    }

    private AiProviderConfig config(String code) {
        if ("backup".equals(code)) {
            return AiProviderConfig.create("backup", "Backup", "https://example.com/v1", "backup-model",
                    "sk-backup123456", true, false, 30_000, 2, 120, 500, 1L);
        }
        return AiProviderConfig.create("mock", "Mock", "https://example.com/v1", "base-model",
                "sk-1234567890", true, true, 30_000, 2, 150, 600, 1L);
    }
}