package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.Builder;
import com.alibaba.cloud.ai.graph.agent.ReactAgent;
import com.alibaba.cloud.ai.graph.agent.hook.Hook;
import com.alibaba.cloud.ai.graph.agent.hook.modelcalllimit.ModelCallLimitHook;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import com.alibaba.cloud.ai.graph.state.ReplaceAllWith;
import com.alibaba.cloud.ai.graph.state.StateSnapshot;
import com.alibaba.cloud.ai.graph.streaming.OutputType;
import com.alibaba.cloud.ai.graph.streaming.StreamingOutput;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.ai.api.constant.AiVendor;
import com.youyu.ai.api.constant.vendor.VendorParams;
import com.youyu.ai.domain.model.*;
import com.youyu.ai.domain.service.ConversationAgent;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * 会话执行端口的 ReactAgent 实现：唯一装配 Spring AI Alibaba ReactAgent 的地方。
 * <p>
 * 同一用户同一会话复用稳定 threadId（{@code ai-chat/{userId}/{conversationId}}），
 * 会话上下文由 saver 里的 Agent 状态维护，每轮只把本轮提问交给 Agent。
 * Agent 实例按「提供商配置版本 + 实际调用参数（model / temperature / maxTokens）」缓存复用；
 * 系统提示、商品锚点与上下文窗口都在请求级 ModelInterceptor 里处理，不写进共享实例。
 * <p>
 * 失败不在这里换模型重试：首段输出前失败把状态恢复到本轮调用前（H5 可复用同一轮重新请求，并重新计算路由）；
 * 输出后中断抛 {@link AiStreamAbortedException}，并把「本轮提问 + 半截回答」修复进 Agent 状态，
 * 使下一轮上下文与页面历史一致。
 */
@Slf4j
@Component
public class ReactAgentConversationAdapter implements ConversationAgent {

    private static final String AGENT_NAME = "youyu-ai-chat";

    private static final String STATE_MESSAGES_KEY = "messages";

    /** 会话摘要默认提示词：保留会继续用到的信息，输出中文分点摘要 */
    private static final String SUMMARY_PROMPT = """
            你负责把下面的历史对话压缩成一份简明摘要，供后续对话继续使用。
            要求：
            1. 保留用户身份/背景、关注点与明确要求，保留已确认的结论、关键事实、数字、编号、商品ID等；不要保留商品是否有货、是否上架等会过期的状态信息；
            2. 记录尚未解决的问题和后续待办；
            3. 只输出摘要内容，用中文分点表述，不要编造未出现的信息，不要输出无关说明。

            历史对话：
            %s""";

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private com.youyu.ai.domain.service.ModelCatalog modelCatalog;

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    @Resource
    private BaseCheckpointSaver checkpointSaver;

    @Resource
    private AiTurnRecorderRegistry recorderRegistry;

    @Resource
    private ModelCallStreamingInterceptor modelCallStreamingInterceptor;

    @Resource
    private ToolCallInterceptor toolCallInterceptor;

    @Resource
    private ProductFactsTool productFactsTool;

    /** 商品事实工具开关（关闭后不注册任何业务工具） */
    @Value("${youyu.ai.tool.product-facts.enabled:true}")
    private boolean productFactsEnabled = true;

    /** 同一工具在单轮提问内最多被调用的次数 */
    @Value("${youyu.ai.tool.max-calls-per-tool:2}")
    private int maxCallsPerTool = 2;

    /** 单轮提问内所有工具调用总次数上限（防止工具循环拖长回答） */
    @Value("${youyu.ai.tool.max-total-calls-per-turn:4}")
    private int maxTotalToolCalls = 4;

    /** SSE tool_result 结果正文最大字符数；完整结果仍落 yy_ai_tool_call */
    @Value("${youyu.ai.tool.sse-result-max-chars:2048}")
    private int sseResultMaxChars = 2048;

    /**
     * 每个工具调用预留给 Agent 外层输出流超时的等待预算（毫秒）。
     * 模型请求本身仍由 ChatClient 的 provider timeoutMs 单独控制；外层流超时要覆盖合法的工具执行等待，
     * 避免提供商超时较短（最低 1000ms）时商品工具（读超时 2000ms）被外层提前中断。
     */
    @Value("${youyu.ai.tool.outer-timeout-allowance-ms:3000}")
    private long toolWaitAllowanceMs = 3000L;

    /** 每个会话保留的检查点条数：状态只增不减，必须限制保留数 */
    @Value("${youyu.ai.conversation.checkpoints-retained:1}")
    private int checkpointsRetained = 1;



    private final Cache<AgentKey, ReactAgent> agents = Caffeine.newBuilder()
            .maximumSize(64)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    @Override
    public ChatRunResult stream(ChatRunRequest request, Consumer<ChatStreamEvent> onEvent) {
        AiProviderConfig provider = providerCatalog.require(request.target().providerCode());
        String threadId = ConversationAgent.threadId(request.userId(), request.conversationId());
        AiTurnRecorder recorder = recorderRegistry.register(request.turnId(), request.conversationId(),
                request.userId(), onEvent, sseResultMaxChars);
        try {
            return attempt(provider, request, request.target(), threadId, onEvent, recorder);
        } finally {
            // 正常返回后也关闭采集器：流收尾后迟到的工具回调不再下发 SSE / 写账本
            recorder.close();
            recorderRegistry.remove(request.turnId(), recorder);
        }
    }

    /**
     * 针对指定提供商执行一轮。首段输出前失败时把 Agent 状态恢复到最后一次成功检查点之前的
     * 消息列表（去掉本轮提问），避免重试时同一提问被追加两次。
     */
    private ChatRunResult attempt(AiProviderConfig config, ChatRunRequest request, ChatTarget target,
                                  String threadId, Consumer<ChatStreamEvent> onEvent, AiTurnRecorder recorder) {
        String model = target.model();
        ConversationPolicy policy = request.policy() == null ? ConversationPolicy.defaults() : request.policy();
        ReactAgent agent = agentOf(config, target, policy);
        CompiledGraph graph = agent.getAndCompileGraph();
        Optional<List<Message>> messagesBeforeTurn = messagesOf(graph, threadId);
        SummaryUsageTracker summaryUsage = new SummaryUsageTracker(recorder, config.getProviderCode(), model,
                target.inputPricePer1k(), target.outputPricePer1k());
        RunnableConfig runConfig = runConfigOf(threadId, request, config, target, summaryUsage, policy);
        AttemptCapture capture = new AttemptCapture(onEvent);
        long[] fluxCompletedAt = {0L};
        long streamStartedAt = System.currentTimeMillis();
        try {
            Flux<NodeOutput> outputs = agent.stream(inputMessages(request), runConfig);
            // Reactor timeout 是相邻信号之间的超时（以及首信号超时），模型调用等待期间有流式信号，
            // 但工具执行期间没有新 NodeOutput；因此外层流超时要叠加本工具轮允许的等待预算。
            // 模型请求自身的超时由 ClientOptions.timeout(Duration) 按 provider timeoutMs 单独保证。
            long toolBudgetMs = toolEnabled()
                    ? Math.max(0L, maxTotalToolCalls) * Math.max(0L, toolWaitAllowanceMs)
                    : 0L;
            long outerTimeoutMs = Math.max(1L, config.getTimeoutMs()) + toolBudgetMs;
            outputs.timeout(Duration.ofMillis(outerTimeoutMs))
                    .doOnNext(capture::accept)
                    .doOnComplete(() -> fluxCompletedAt[0] = System.currentTimeMillis())
                    .blockLast();
        } catch (GraphRunnerException e) {
            // 仅兜底 agent.stream 同步初始化异常；当前 SAA 实现返回 Flux 前不会抛该异常，
            // 同步抛出时尚未进入模型输出，capture 必为空。
            restoreState(graph, runConfig, messagesBeforeTurn, null, null, null);
            throw new IllegalStateException("AI 会话执行失败: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            // 外层超时 / 异常退出时，已开始但未完成的工具调用统一按超时收尾并补发一次 tool_result，
            // 同时关闭采集器忽略迟到回调，避免工具记录丢失或重复事件
            if (recorder != null) {
                recorder.abortUnfinishedToolCalls();
            }
            ChatRunMeta meta = metaOf(config, target, capture, summaryUsage, recorder);
            // 已执行过工具调用也算本轮已产出：按 PARTIAL 保留工具调用记录（否则记录丢失、重试口径前后端不一致）
            boolean hasToolCalls = recorder != null && !recorder.toolCalls().isEmpty();
            if (capture.hasOutput(recorder) || hasToolCalls) {
                String reasoning = recorder == null ? "" : recorder.reasoning();
                restoreState(graph, runConfig, messagesBeforeTurn, request.question(), capture.answer(), reasoning);
                throw new AiStreamAbortedException(capture.answer(), reasoning,
                        recorder == null ? List.of() : recorder.toolCalls(),
                        recorder == null ? List.of() : recorder.modelCalls(),
                        recorder == null ? List.of() : recorder.summaryCalls(), meta, e);
            }
            restoreState(graph, runConfig, messagesBeforeTurn, null, null, null);
            boolean hasUsage = recorder != null && recorder.modelCalls().stream()
                    .anyMatch(call -> call.promptTokens() > 0 || call.completionTokens() > 0);
            boolean hasSummary = recorder != null && !recorder.summaryCalls().isEmpty();
            if (hasUsage || hasSummary) {
                // 客户端取消发生在模型已返回 usage 之后（如工具启动前取消）：仍按 AiStreamFailedException
                // 带出真实模型 / 摘要调用事实结算费用，cause 保留 AiStreamCancelledException
                throw new AiStreamFailedException(e, meta, recorder.modelCalls(), recorder.summaryCalls());
            }
            if (e instanceof AiStreamCancelledException) {
                throw e;
            }
            throw e;
        }
        long streamReturnedAt = System.currentTimeMillis();
        long lastDeltaAt = capture.lastDeltaAt();
        long fluxCompleted = fluxCompletedAt[0];
        log.info("AI 会话图收尾耗时: conversationId={}, provider={}, model={}, streamMs={}, "
                        + "lastDeltaToFluxCompleteMs={}, fluxCompleteToReturnMs={}, lastDeltaToReturnMs={}",
                request.conversationId(), config.getProviderCode(), model,
                streamReturnedAt - streamStartedAt,
                lastDeltaAt == 0L ? -1L : fluxCompleted - lastDeltaAt,
                fluxCompleted == 0L ? -1L : streamReturnedAt - fluxCompleted,
                lastDeltaAt == 0L ? -1L : streamReturnedAt - lastDeltaAt);
        return new ChatRunResult(capture.answer(),
                recorder == null ? "" : recorder.reasoning(),
                recorder == null ? List.of() : recorder.toolCalls(),
                recorder == null ? List.of() : recorder.modelCalls(),
                metaOf(config, target, capture, summaryUsage, recorder),
                recorder == null ? List.of() : recorder.summaryCalls());
    }

    private ChatRunMeta metaOf(AiProviderConfig config, ChatTarget target, AttemptCapture capture,
                               SummaryUsageTracker summaryUsage, AiTurnRecorder recorder) {
        boolean hasRecordedModelCalls = recorder != null && !recorder.modelCalls().isEmpty();
        int promptTokens = hasRecordedModelCalls ? recorder.promptTokens() : capture.promptTokens();
        int completionTokens = hasRecordedModelCalls ? recorder.completionTokens() : capture.completionTokens();
        // recorder 存在时摘要调用已独立记账，用它汇总
        int summaryPrompt = recorder != null ? recorder.summaryPromptTokens() : summaryUsage.promptTokens();
        int summaryCompletion = recorder != null ? recorder.summaryCompletionTokens() : summaryUsage.completionTokens();
        return new ChatRunMeta(config.getProviderCode(), target.model(), target.inputPricePer1k(),
                target.outputPricePer1k(),
                promptTokens + summaryPrompt,
                completionTokens + summaryCompletion);
    }

    private RunnableConfig runConfigOf(String threadId, ChatRunRequest request, AiProviderConfig config,
                                       ChatTarget target, SummaryUsageTracker summaryUsage,
                                       ConversationPolicy policy) {
        RunnableConfig.Builder builder = RunnableConfig.builder()
                .threadId(threadId)
                .checkpointsNumRetained(checkpointsRetained)
                .addMetadata(RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, request.systemPrompt())
                .addMetadata(RequestContextInterceptor.CONTEXT_MODEL_CALL_BUDGET,
                        new RequestContextInterceptor.ModelCallBudget(policy.maxModelCallsPerRun()))
                .addMetadata(ConversationSummaryHook.SUMMARY_USAGE_TRACKER, summaryUsage)
                .addMetadata(AiRunMetadata.TURN_ID, request.turnId() == null ? "" : request.turnId().toString())
                .addMetadata(AiRunMetadata.PROVIDER_CODE, config.getProviderCode())
                .addMetadata(AiRunMetadata.MODEL, target.model())
                .addMetadata(AiRunMetadata.INPUT_PRICE_PER_1K, target.inputPricePer1k())
                .addMetadata(AiRunMetadata.OUTPUT_PRICE_PER_1K, target.outputPricePer1k());
        addVendorMetadata(builder, config, target);
        if (request.productId() != null) {
            builder.addMetadata(RequestContextInterceptor.CONTEXT_PRODUCT_ID, request.productId().toString());
        }
        return builder.build();
    }

    /**
     * 把「生效的思考字段/口径」写进运行元数据，采集拦截器据此按厂商取值，不再靠猜 key。
     * <p>
     * 优先级：模型级 vendor_params &gt; 厂商级 vendor_params &gt; 枚举默认；都没有时留空走兜底扫描。
     */
    private void addVendorMetadata(RunnableConfig.Builder builder, AiProviderConfig config, ChatTarget target) {
        VendorParams params = VendorParamsResolver.ofProvider(config);
        AiModelConfig modelConfig = modelCatalog.findEnabledChat(target.modelId()).orElse(null);
        VendorParamsResolver.merge(params, VendorParamsResolver.ofModel(config, modelConfig));
        AiVendor vendor = AiVendor.of(config.getVendor());
        String reasoningKey = VendorParamsResolver.reasoningKey(vendor, params);
        String reasoningMode = VendorParamsResolver.reasoningMode(vendor, params);
        if (StringUtils.hasText(reasoningKey)) {
            builder.addMetadata(AiRunMetadata.REASONING_KEY, reasoningKey);
        }
        if (StringUtils.hasText(reasoningMode)) {
            builder.addMetadata(AiRunMetadata.REASONING_MODE, reasoningMode);
        }
    }

    private ReactAgent agentOf(AiProviderConfig config, ChatTarget target, ConversationPolicy policy) {
        AgentKey key = new AgentKey(config.getProviderCode(), config.getConfigVersion(), target.model(),
                target.temperature(), target.maxTokens(), policy);
        return agents.get(key, k -> buildAgent(config, target, policy));
    }

    private ReactAgent buildAgent(AiProviderConfig config, ChatTarget target, ConversationPolicy policy) {
        String model = target.model();
        Double temperature = target.temperature();
        Integer maxTokens = target.maxTokens();
        ToolCallingChatOptions.Builder<?> options = ToolCallingChatOptions.builder().model(model);
        if (temperature != null) {
            options.temperature(temperature);
        }
        if (maxTokens != null) {
            options.maxTokens(maxTokens);
        }
        // 工具可用性还要与模型调用预算联动：上限 1 时一次工具调用后没有第二次模型调用生成回答，
        // 因此不注册工具，系统提示同步关闭商品查询能力
        boolean toolsAvailable = toolEnabled() && policy.toolsAvailable();
        // 工具定义同时放进本轮模型选项：SAA 的 AgentLlmNode 只把 AgentToolNode 的工具定义留在节点侧，
        // ModelRequest.options 默认不带 toolCallbacks；RequestContextInterceptor 需要以这里为基底补齐，
        // 否则工具定义到不了模型请求，模型发起的工具调用会被判定为 Tool not available。
        List<ToolCallback> toolCallbacks = toolsAvailable
                ? List.of(ToolCallbacks.from(productFactsTool))
                : List.of();
        if (!toolCallbacks.isEmpty()) {
            options.toolCallbacks(toolCallbacks);
        }
        List<Hook> hooks = new ArrayList<>();
        // 先清理模型历史 / 检查点里的非法无参工具入参，再交给摘要压缩
        hooks.add(new ToolCallHistorySanitizerHook());
        if (policy.summaryEnabled()) {
            SummaryChatModel summaryModel = new SummaryChatModel(chatClientRegistry.chatModelOf(config), model);
            hooks.add(new ConversationSummaryHook(summaryModel, policy.summaryTriggerTokens(),
                    policy.summaryKeepMessages(), policy.summaryCharsPerToken(), SUMMARY_PROMPT));
        }
        hooks.add(ModelCallLimitHook.builder()
                .runLimit(policy.maxModelCallsPerRun())
                .exitBehavior(ModelCallLimitHook.ExitBehavior.ERROR)
                .build());
        log.info("构建 AI 会话 Agent: provider={}, model={}, temperature={}, maxTokens={}, policy={}, productTool={}",
                config.getProviderCode(), model, temperature, maxTokens, policy, toolsAvailable);
        Builder agentBuilder = ReactAgent.builder()
                .name(AGENT_NAME)
                .chatClient(chatClientRegistry.clientOf(config))
                .interceptors(List.of(
                        // 第一个是链的最外层：先识别同步异常兜底响应，再处理请求态上下文与窗口
                        new SyncFailureGuardInterceptor(),
                        new RequestContextInterceptor(options.build(), maxCallsPerTool, maxTotalToolCalls),
                        new ContextWindowInterceptor(policy.contextMessages())))
                .streamingInterceptors(List.of(modelCallStreamingInterceptor))
                .interceptors(toolCallInterceptor)
                .returnReasoningContents(true)
                .hooks(hooks)
                .saver(saverOf(checkpointSaver))
                .stateSerializer(new SpringAIStateSerializer())
                // 框架捕获工具异常转换为普通响应时也只返回固定占位，不把异常原文带进模型 / 检查点
                .toolExecutionExceptionProcessor(ToolCallInterceptor.SAFE_EXCEPTION_PROCESSOR);
        if (toolsAvailable) {
            // 只注册只读商品事实工具；上限约束工具循环，避免模型反复调用拖长首字与总耗时
            agentBuilder.tools(toolCallbacks)
                    .toolCallLimits(maxCallsPerTool, maxTotalToolCalls);
        }
        return agentBuilder.build();
    }

    /** 工具是否启用：配置开关打开且工具 Bean 已启用（单测未注入工具 Bean 时为 false） */
    private boolean toolEnabled() {
        return productFactsEnabled && productFactsTool != null && productFactsTool.isEnabled();
    }

    /** 检查点存储统一包一层写入脱敏；已包装过则不重复包 */
    private static BaseCheckpointSaver saverOf(BaseCheckpointSaver saver) {
        return saver instanceof SanitizingCheckpointSaver ? saver : new SanitizingCheckpointSaver(saver);
    }

    /**
     * 构造本轮输入：评测导入的历史逐条还原（user + assistant），最后追加本轮提问；
     * 普通会话 history 为空，等价于只发送本轮 UserMessage。
     */
    private List<Message> inputMessages(ChatRunRequest request) {
        List<Message> messages = new ArrayList<>();
        for (ChatHistoryTurn turn : request.history()) {
            if (StringUtils.hasText(turn.userContent())) {
                messages.add(new UserMessage(turn.userContent()));
            }
            if (StringUtils.hasText(turn.assistantContent())) {
                messages.add(AssistantMessage.builder().content(turn.assistantContent()).build());
            }
        }
        messages.add(new UserMessage(request.question()));
        return messages;
    }

    /** 读取当前线程已保存的消息列表；没有状态视为全新会话（空列表）；读取异常返回 empty（跳过状态修复） */
    @SuppressWarnings("unchecked")
    private Optional<List<Message>> messagesOf(CompiledGraph graph, String threadId) {
        try {
            RunnableConfig readConfig = RunnableConfig.builder().threadId(threadId).build();
            Optional<StateSnapshot> snapshot = graph.stateOf(readConfig);
            if (snapshot.isEmpty()) {
                return Optional.of(new ArrayList<>());
            }
            return Optional.of(snapshot.get().state().value(STATE_MESSAGES_KEY)
                    .filter(List.class::isInstance)
                    .map(value -> new ArrayList<>((List<Message>) value))
                    .orElseGet(ArrayList::new));
        } catch (RuntimeException e) {
            log.warn("读取 AI 会话状态失败，跳过状态修复: threadId={}", threadId, e);
            return Optional.empty();
        }
    }

    /**
     * 把 Agent 状态里的消息列表恢复为 {@code messagesBeforeTurn}（失败重跑前），
     * 或补上「本轮提问 + 半截回答」（流式中断后，与页面历史保持一致）。
     */
    private void restoreState(CompiledGraph graph, RunnableConfig runConfig,
                              Optional<List<Message>> messagesBeforeTurn, String question, String partialAnswer,
                              String partialReasoning) {
        if (messagesBeforeTurn.isEmpty()) {
            return;
        }
        try {
            List<Message> repaired = new ArrayList<>(messagesBeforeTurn.get());
            if (question != null) {
                repaired.add(new UserMessage(question));
                String answer = partialAnswer == null ? "" : partialAnswer;
                String reasoning = partialReasoning == null ? "" : partialReasoning;
                if (!answer.isEmpty() || !reasoning.isEmpty()) {
                    Map<String, Object> properties = new java.util.HashMap<>();
                    if (!reasoning.isEmpty()) {
                        properties.put("reasoningContent", reasoning);
                    }
                    repaired.add(AssistantMessage.builder().content(answer).properties(properties).build());
                }
            }
            graph.updateState(runConfig, Map.of(STATE_MESSAGES_KEY, ReplaceAllWith.of(repaired)), null);
        } catch (Exception e) {
            log.warn("恢复 AI 会话状态失败: threadId={}", runConfig.threadId().orElse(""), e);
        }
    }

    /** Agent 缓存键：同一提供商配置版本 + 实际调用参数才会复用同一个 ReactAgent */
    private record AgentKey(String providerCode, long configVersion, String model, Double temperature,
                            Integer maxTokens, ConversationPolicy policy) {
    }

    /** 单次执行的过程数据：只收模型节点的流式增量与 usage */
    private static final class AttemptCapture {

        private final Consumer<ChatStreamEvent> onEvent;
        private final StringBuilder answer = new StringBuilder();
        private int promptTokens;
        private int completionTokens;
        private long lastDeltaAt;

        private AttemptCapture(Consumer<ChatStreamEvent> onEvent) {
            this.onEvent = onEvent;
        }

        private void accept(NodeOutput output) {
            Usage usage = output.tokenUsage();
            if (usage != null) {
                Integer prompt = usage.getPromptTokens();
                if (prompt > 0) {
                    promptTokens = prompt;
                }
                Integer completion = usage.getCompletionTokens();
                if (completion > 0) {
                    completionTokens = completion;
                }
            }
            if (output instanceof StreamingOutput<?> streaming
                    && streaming.getOutputType() == OutputType.AGENT_MODEL_STREAMING
                    && streaming.message() instanceof AssistantMessage message) {
                String text = message.getText();
                if (StringUtils.hasLength(text)) {
                    answer.append(text);
                    lastDeltaAt = System.currentTimeMillis();
                    onEvent.accept(ChatStreamEvent.delta(text));
                }
            }
        }

        private boolean hasAnswer() {
            return !answer.isEmpty();
        }

        private boolean hasOutput(AiTurnRecorder recorder) {
            return hasAnswer() || (recorder != null && recorder.hasReasoning());
        }

        private String answer() {
            return answer.toString();
        }

        private int promptTokens() {
            return promptTokens;
        }

        private int completionTokens() {
            return completionTokens;
        }

        private long lastDeltaAt() {
            return lastDeltaAt;
        }
    }
}