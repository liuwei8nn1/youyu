package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.Checkpoint;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiStreamAbortedException;
import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.ChatRunMeta;
import com.youyu.ai.domain.model.ChatRunRequest;
import com.youyu.ai.domain.model.ChatRunResult;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.ai.domain.model.ConversationPolicy;
import com.youyu.ai.domain.service.ConversationAgent;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.ai.support.MockChatModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ReactAgent 会话适配层测试（真实 ReactAgent + MemorySaver + MockChatModel，不联网不落库）。
 * <p>
 * 重点：跨轮状态连续性、请求级系统提示与窗口（不改状态）、模型参数覆盖、首段输出前失败恢复状态
 * （不重复追加提问，重试由上层换模型重新请求）、同步异常兜底响应识别、吐字后中断带现场并修复状态、检查点保留条数。
 */
class ReactAgentConversationAdapterTest {

    private static final long USER = 1001L;
    private static final long CONVERSATION_ID = 55L;
    private static final long PRODUCT_ID = 888L;
    private static final long TURN_ID = 7001L;
    private static final String SYSTEM_PROMPT = "你是商城的 AI 助理";
    private static final String THREAD_ID = ConversationAgent.threadId(USER, CONVERSATION_ID);

    /** 当前用例的模型级策略（由 adapter 辅助方法设定，request 构造时带上） */
    private ConversationPolicy policy = ConversationPolicy.defaults();

    @Test
    @DisplayName("单轮流式：只回调增量文本，返回完整回答与实际用量、模型")
    void singleTurnStreamsDeltasAndReturnsMeta() {
        MockChatModel model = MockChatModel.streaming(List.of("你好", "，世界"), 10, 2);
        ReactAgentConversationAdapter adapter = adapter(10, model);
        List<ChatStreamEvent> events = new ArrayList<>();

        ChatRunResult result = adapter.stream(request("问题1", null, null, null), events::add);

        assertEquals("你好，世界", result.answer());
        ChatRunMeta meta = result.meta();
        assertEquals("mock", meta.providerCode());
        assertEquals("base-model", meta.model(), "未配置场景路由时使用排序第一的启用 CHAT 模型");
        assertEquals(10, meta.promptTokens());
        assertEquals(2, meta.completionTokens());
        assertEquals(meta.costMicros(), (10L * 150 + 2L * 600) * 10L);
        assertEquals(2, events.size());
        assertEquals(ChatStreamEvent.TYPE_DELTA, events.get(0).type());
        assertEquals("你好", events.get(0).text());
        assertEquals("，世界", events.get(1).text());

        // 首轮模型输入：system 在最前，本轮提问在最后
        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(2, instructions.size());
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        assertEquals(SYSTEM_PROMPT, instructions.get(0).getText());
        assertEquals("问题1", instructions.get(1).getText());
        assertEquals("base-model", model.getLastPrompt().getOptions().getModel());
    }

    @Test
    @DisplayName("多轮：同一会话复用状态，第二轮模型输入包含上一轮提问与回答")
    void secondTurnSeesPreviousTurnFromAgentState() {
        MockChatModel model = MockChatModel.streaming(List.of("上一轮回答"), 5, 3);
        ReactAgentConversationAdapter adapter = adapter(10, model);

        adapter.stream(request("上一轮提问", null, null, null), event -> { });
        ChatRunResult second = adapter.stream(request("本轮提问", null, null, null), event -> { });

        assertEquals("上一轮回答", second.answer());
        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(4, instructions.size(), "system + 上一轮提问 + 上一轮回答 + 本轮提问");
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        assertEquals("上一轮提问", instructions.get(1).getText());
        assertEquals("上一轮回答", instructions.get(2).getText());
        assertEquals("本轮提问", instructions.get(3).getText());
    }

    @Test
    @DisplayName("上下文窗口只改本次请求：超过窗口的旧历史不进模型，检查点状态不裁剪")
    void contextWindowTrimsRequestOnly() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel model = MockChatModel.streaming(List.of("回答"), 5, 3);
        ReactAgentConversationAdapter adapter = adapter(3, model, saver);

        adapter.stream(request("问题1", null, null, null), event -> { });
        adapter.stream(request("问题2", null, null, null), event -> { });
        adapter.stream(request("问题3", null, null, null), event -> { });

        // 状态里历史：[U1, A1, U2, A2]；窗口取最近 3 条 = [A1, U2, A2] → 裁到用户消息起头 → [U2, A2]，
        // 首条用户提问始终保留，再接本轮 U3
        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(5, instructions.size(), "system + U1(首条提问始终保留) + U2 + A2 + U3");
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        assertEquals("问题1", instructions.get(1).getText());
        assertEquals("问题2", instructions.get(2).getText());
        assertEquals("回答", instructions.get(3).getText());
        assertEquals("问题3", instructions.get(4).getText());

        // 检查点里仍是完整历史（窗口不落状态）
        List<Message> stateMessages = latestMessages(saver);
        assertEquals(6, stateMessages.size(), "U1 A1 U2 A2 U3 A3：窗口只改请求，不裁状态");
    }

    @Test
    @DisplayName("场景模型与生成参数覆盖：实际模型名进入结果，参数传给模型")
    void targetModelAndSamplingOptionsOverride() {
        MockChatModel model = MockChatModel.streaming(List.of("答"), 4, 1);
        ReactAgentConversationAdapter adapter = adapter(10, model);

        ChatRunResult result = adapter.stream(request("问题", "custom-model", 0.2, 128), event -> { });

        assertEquals("custom-model", result.meta().model());
        assertEquals("custom-model", model.getLastPrompt().getOptions().getModel());
        assertEquals(0.2, model.getLastPrompt().getOptions().getTemperature());
        assertEquals(128, model.getLastPrompt().getOptions().getMaxTokens());
    }

    @Test
    @DisplayName("首段输出前失败：状态恢复到本轮调用前，H5 复用同一轮重试不重复追加提问")
    void failureBeforeFirstTokenRestoresStateAndDoesNotDuplicateQuestion() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel primary = MockChatModel.failing(new IllegalStateException("主挂"));
        MockChatModel retryModel = MockChatModel.streaming(List.of("备"), 3, 1);
        ReactAgentConversationAdapter adapter = adapter(saver, primary, retryModel);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.stream(request("问题", null, null, null), event -> { }));
        assertEquals("主挂", thrown.getMessage());
        assertTrue(latestMessages(saver).isEmpty(), "首段输出前失败后状态恢复到本轮调用前");

        // 上层（自动模式重新计算路由后）用另一个提供商复用同一轮重试：状态里只有一条本轮提问
        List<ChatStreamEvent> events = new ArrayList<>();
        ChatRunResult retry = adapter.stream(request("extra", "问题", null, null, null), events::add);

        assertEquals("备", retry.answer());
        assertEquals("extra", retry.meta().providerCode());
        assertEquals("extra-model", retry.meta().model());
        assertEquals(3, retry.meta().promptTokens());
        assertEquals(1, retry.meta().completionTokens());
        assertEquals(1, events.size());
        assertEquals("备", events.get(0).text());

        List<Message> instructions = retryModel.getLastPrompt().getInstructions();
        assertEquals(2, instructions.size(), "重试那次只看到 system + 本轮提问，没有重复的提问");
        assertEquals("问题", instructions.get(1).getText());
        List<Message> stateMessages = latestMessages(saver);
        assertEquals(2, stateMessages.size(), "最终状态：问题 + 回答（一条提问、一条回答）");
        assertEquals("问题", stateMessages.get(0).getText());
        assertEquals("备", stateMessages.get(1).getText());
    }

    @Test
    @DisplayName("吐字后断流：抛 AiStreamAbortedException 带半截回答与现场，不自动换模型重试，状态补齐半截回答")
    void abortAfterFirstTokenCarriesPartialAndRepairsState() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel primary = MockChatModel.streamingThenFailing(List.of("半", "截"), 7, 2,
                new IllegalStateException("断流"));
        MockChatModel fallback = MockChatModel.streaming(List.of("备"), 3, 1);
        ReactAgentConversationAdapter adapter = adapter(saver, primary, fallback);
        List<ChatStreamEvent> events = new ArrayList<>();

        AiStreamAbortedException thrown = assertThrows(AiStreamAbortedException.class,
                () -> adapter.stream(request("问题", null, null, null), events::add));

        assertEquals("半截", thrown.getAnswer());
        assertEquals("半截", events.stream().map(ChatStreamEvent::text)
                .reduce("", String::concat));
        assertEquals("断流", thrown.getCause().getMessage());
        ChatRunMeta meta = thrown.getMeta();
        assertEquals("mock", meta.providerCode());
        assertEquals("base-model", meta.model());
        assertEquals(7, meta.promptTokens());
        assertEquals(2, meta.completionTokens());
        assertNull(fallback.getLastPrompt(), "吐过字后不能再自动换模型重试");

        // 状态修复为：本轮提问 + 半截回答，下一轮上下文与页面历史一致
        List<Message> stateMessages = latestMessages(saver);
        assertEquals(2, stateMessages.size());
        assertEquals("问题", stateMessages.get(0).getText());
        assertInstanceOf(AssistantMessage.class, stateMessages.get(1));
        assertEquals("半截", stateMessages.get(1).getText());
    }

    @Test
    @DisplayName("同步异常兜底响应（Exception: 前缀）被识别转抛，不当作成功回答")
    void synchronousFailureMessageIsRethrownInsteadOfCommittedAsAnswer() {
        MockChatModel primary = MockChatModel.failing(new IllegalStateException("主挂"));
        ReactAgentConversationAdapter adapter = adapter(10, primary);

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> adapter.stream(request("问题", null, null, null), event -> { }));
        assertEquals("主挂", thrown.getMessage());
    }

    @Test
    @DisplayName("每轮限制检查点保留条数，状态只增不减也不会线性堆积")
    void checkpointsAreRetainedPerRun() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel model = MockChatModel.streaming(List.of("回答"), 5, 3);
        ReactAgentConversationAdapter adapter = adapter(10, model, saver);

        adapter.stream(request("问题1", null, null, null), event -> { });
        adapter.stream(request("问题2", null, null, null), event -> { });

        RunnableConfig config = RunnableConfig.builder().threadId(THREAD_ID).build();
        java.util.Collection<Checkpoint> checkpoints = saver.list(config);
        assertTrue(checkpoints.size() <= 1, "checkpoints.numRetained=1，实际保留 " + checkpoints.size());
        assertEquals(4, latestMessages(saver).size(), "状态仍完整：U1 A1 U2 A2");
    }

    @Test
    @DisplayName("达到阈值触发摘要压缩：保留首条提问与摘要+最近几轮，摘要用量计入本轮")
    void summarizationCompressesOldHistoryAndKeepsRecentTurns() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel model = MockChatModel.streaming(List.of("回答"), 5, 3);
        ReactAgentConversationAdapter adapter = summaryAdapter(10, saver, model, 1, 2);

        adapter.stream(request("问题1", null, null, null), event -> { });
        adapter.stream(request("问题2", null, null, null), event -> { });
        ChatRunResult third = adapter.stream(request("问题3", null, null, null), event -> { });

        // 第 3 轮前消息 [U1,A1,U2,A2,U3] 共 5 条 ≥ keep(2)+2；摘要 call 一次(5/3) + 正文 5/3
        assertEquals(10, third.meta().promptTokens());
        assertEquals(6, third.meta().completionTokens());

        // 第三轮模型输入：system 前置并折叠摘要；保留首条提问 + 最近完整一轮(U2,A2) + 本轮提问
        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(5, instructions.size());
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        String systemText = instructions.get(0).getText();
        assertTrue(systemText.startsWith(SYSTEM_PROMPT));
        assertTrue(systemText.contains("## Previous conversation summary:"));
        assertEquals("问题1", instructions.get(1).getText());
        assertEquals("问题2", instructions.get(2).getText());
        assertEquals("回答", instructions.get(3).getText());
        assertEquals("问题3", instructions.get(4).getText());

        // 状态形态：首条提问 + 摘要 SystemMessage + 最近完整一轮 + 本轮问答（旧回答 A1 已被摘要掉）
        List<Message> stateMessages = latestMessages(saver);
        assertEquals(6, stateMessages.size());
        assertEquals("问题1", stateMessages.get(0).getText());
        assertInstanceOf(SystemMessage.class, stateMessages.get(1));
        assertTrue(stateMessages.get(1).getText().startsWith("## Previous conversation summary:"));
        assertEquals("问题2", stateMessages.get(2).getText());
        assertEquals("回答", stateMessages.get(3).getText());
        assertEquals("问题3", stateMessages.get(4).getText());
        assertEquals("回答", stateMessages.get(5).getText());
    }

    @Test
    @DisplayName("摘要失败时保留原历史不压缩，不把失败文本写进状态")
    void summarizationFailureKeepsHistoryUntouched() throws Exception {
        MemorySaver saver = new MemorySaver();
        MockChatModel model = MockChatModel.streamingWithCallFailure(List.of("回答"), 5, 3,
                new IllegalStateException("摘要挂了"));
        ReactAgentConversationAdapter adapter = summaryAdapter(10, saver, model, 1, 2);

        adapter.stream(request("问题1", null, null, null), event -> { });
        adapter.stream(request("问题2", null, null, null), event -> { });
        ChatRunResult third = adapter.stream(request("问题3", null, null, null), event -> { });

        assertEquals("回答", third.answer());
        assertEquals(5, third.meta().promptTokens(), "摘要失败无用量，只计正文用量");
        assertEquals(3, third.meta().completionTokens());

        List<Message> stateMessages = latestMessages(saver);
        assertEquals(6, stateMessages.size(), "U1 A1 U2 A2 U3 A3 完整保留，未被压缩");
        assertTrue(stateMessages.stream().noneMatch(m -> m instanceof SystemMessage), "状态里不能写入失败摘要");

        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(6, instructions.size(), "system + 完整历史 + 本轮提问");
        assertEquals("问题1", instructions.get(1).getText());
    }

    @Test
    @DisplayName("窗口裁剪时摘要不丢失：摘要始终折叠在系统提示最前面")
    void summarySurvivesContextWindowTrim() {
        MemorySaver saver = new MemorySaver();
        MockChatModel model = MockChatModel.streaming(List.of("回答"), 5, 3);
        ReactAgentConversationAdapter adapter = summaryAdapter(1, saver, model, 1, 2);

        adapter.stream(request("问题1", null, null, null), event -> { });
        adapter.stream(request("问题2", null, null, null), event -> { });
        adapter.stream(request("问题3", null, null, null), event -> { });

        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(3, instructions.size(), "system(含摘要) + 首条提问 + 本轮提问");
        assertInstanceOf(SystemMessage.class, instructions.get(0));
        assertTrue(instructions.get(0).getText().contains("## Previous conversation summary:"));
        assertEquals("问题1", instructions.get(1).getText());
        assertEquals("问题3", instructions.get(2).getText());
    }

    @Test
    @DisplayName("评测导入历史：完整还原用户与助手内容，不重生成历史回答")
    void importedHistoryRestoresAssistantContent() {
        MockChatModel model = MockChatModel.streaming(List.of("新回答"), 5, 3);
        ReactAgentConversationAdapter adapter = adapter(10, model);
        ChatRunRequest request = requestWithHistory("当前追问", List.of(
                new ChatHistoryTurn("第一问", "第一种方案"),
                new ChatHistoryTurn("第二问", "第二种方案")));

        ChatRunResult result = adapter.stream(request, event -> { });

        assertEquals("新回答", result.answer());
        List<Message> instructions = model.getLastPrompt().getInstructions();
        assertEquals(6, instructions.size(), "system + 两轮导入历史 + 当前提问");
        assertEquals("第一问", instructions.get(1).getText());
        assertInstanceOf(AssistantMessage.class, instructions.get(2));
        assertEquals("第一种方案", instructions.get(2).getText());
        assertEquals("第二问", instructions.get(3).getText());
        assertInstanceOf(AssistantMessage.class, instructions.get(4));
        assertEquals("第二种方案", instructions.get(4).getText());
        assertEquals("当前追问", instructions.get(5).getText());
    }

    // ==================== 辅助 ====================

    /** 默认提供商 mock 的单轮请求 */
    private ChatRunRequest request(String question, String model, Double temperature, Integer maxTokens) {
        return request("mock", question, model, temperature, maxTokens);
    }

    private ChatRunRequest request(String providerCode, String question, String model, Double temperature,
                                   Integer maxTokens) {
        String actualModel = model != null ? model : defaultModel(providerCode);
        int inputPrice = "extra".equals(providerCode) ? 100 : 150;
        int outputPrice = "extra".equals(providerCode) ? 400 : 600;
        ChatTarget target = new ChatTarget(providerModelId(providerCode), providerCode, actualModel,
                temperature, maxTokens, inputPrice, outputPrice);
        return new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, question, PRODUCT_ID, SYSTEM_PROMPT,
                target, policy);
    }

    private ChatRunRequest requestWithHistory(String question, List<ChatHistoryTurn> history) {
        ChatTarget target = new ChatTarget(providerModelId("mock"), "mock", defaultModel("mock"),
                null, null, 150, 600);
        return new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, question, PRODUCT_ID, SYSTEM_PROMPT,
                target, policy, history);
    }

    private String defaultModel(String providerCode) {
        return "extra".equals(providerCode) ? "extra-model" : "base-model";
    }

    private Long providerModelId(String providerCode) {
        return "extra".equals(providerCode) ? 3L : 1L;
    }

    private ReactAgentConversationAdapter adapter(int windowSize, MockChatModel primary) {
        return adapter(windowSize, primary, new MemorySaver());
    }

    private ReactAgentConversationAdapter adapter(int windowSize, MockChatModel primary, MemorySaver saver) {
        return build(windowSize, saver, primary, null);
    }

    private ReactAgentConversationAdapter adapter(MemorySaver saver, MockChatModel primary, MockChatModel extra) {
        return build(windowSizeDefault(), saver, primary, extra);
    }

    private int windowSizeDefault() {
        return 10;
    }

    private ReactAgentConversationAdapter summaryAdapter(int windowSize, MemorySaver saver, MockChatModel model,
                                                         int triggerTokens, int keepMessages) {
        ReactAgentConversationAdapter adapter = build(windowSize, saver, model, null);
        policy = new ConversationPolicy(windowSize, 10, true, triggerTokens, keepMessages, 2);
        return adapter;
    }

    /** primary 固定 mock 提供商；extra 编码 extra（用于"换可用提供商重试"） */
    private ReactAgentConversationAdapter build(int windowSize, MemorySaver saver, MockChatModel primary,
                                                MockChatModel extra) {
        AiProviderConfig mockConfig = AiProviderConfig.create("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}");
        AiProviderConfig extraConfig = AiProviderConfig.create("extra", "Extra", "https://example.com/v1",
                "sk-extra123456", true, 30_000, 2, "CUSTOM", 0, "{}");

        mockConfig.setId(1L);
        extraConfig.setId(3L);

        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require("mock")).thenReturn(mockConfig);
        when(providers.require("extra")).thenReturn(extraConfig);

        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenAnswer(inv -> {
            AiProviderConfig config = inv.getArgument(0);
            return "extra".equals(config.getProviderCode()) ? ChatClient.create(extra) : ChatClient.create(primary);
        });
        when(registry.chatModelOf(any())).thenAnswer(inv -> {
            AiProviderConfig config = inv.getArgument(0);
            return "extra".equals(config.getProviderCode()) ? extra : primary;
        });

        AiTurnRecorderRegistry recorderRegistry = new AiTurnRecorderRegistry();
        ModelCallStreamingInterceptor streamingInterceptor = new ModelCallStreamingInterceptor();
        ReflectionTestUtils.setField(streamingInterceptor, "recorderRegistry", recorderRegistry);
        ToolCallInterceptor toolCallInterceptor = new ToolCallInterceptor();
        ReflectionTestUtils.setField(toolCallInterceptor, "recorderRegistry", recorderRegistry);

        ModelCatalog models = mock(ModelCatalog.class);
        when(models.findEnabledChat(anyLong())).thenReturn(Optional.empty());

        ReactAgentConversationAdapter adapter = new ReactAgentConversationAdapter();
        ReflectionTestUtils.setField(adapter, "providerCatalog", providers);
        ReflectionTestUtils.setField(adapter, "modelCatalog", models);
        ReflectionTestUtils.setField(adapter, "chatClientRegistry", registry);
        ReflectionTestUtils.setField(adapter, "checkpointSaver", saver);
        ReflectionTestUtils.setField(adapter, "recorderRegistry", recorderRegistry);
        ReflectionTestUtils.setField(adapter, "modelCallStreamingInterceptor", streamingInterceptor);
        ReflectionTestUtils.setField(adapter, "toolCallInterceptor", toolCallInterceptor);
        ReflectionTestUtils.setField(adapter, "checkpointsRetained", 1);
        ReflectionTestUtils.setField(adapter, "sseResultMaxChars", 2048);
        policy = new ConversationPolicy(windowSize, 10, false, 1000, 6, 2);
        return adapter;
    }

    @SuppressWarnings("unchecked")
    private List<Message> latestMessages(MemorySaver saver) throws Exception {
        Optional<Checkpoint> latest = saver.get(RunnableConfig.builder().threadId(THREAD_ID).build());
        if (latest.isEmpty()) {
            return List.of();
        }
        Object messages = latest.get().getState().get("messages");
        return messages == null ? List.of() : (List<Message>) messages;
    }
}