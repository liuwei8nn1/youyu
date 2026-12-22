package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.CompiledGraph;
import com.alibaba.cloud.ai.graph.NodeOutput;
import com.alibaba.cloud.ai.graph.RunnableConfig;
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
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiStreamAbortedException;
import com.youyu.ai.domain.model.ChatRunMeta;
import com.youyu.ai.domain.model.ChatRunRequest;
import com.youyu.ai.domain.model.ChatRunResult;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ConversationPolicy;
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
 * 降级在这里完成（首段输出前允许一次，切降级前把状态恢复到本轮调用前，避免同一提问重复追加）；
 * 输出后中断抛 {@link AiStreamAbortedException}，并把「本轮提问 + 半截回答」修复进 Agent 状态，
 * 使下一轮上下文与页面历史一致。
 */
@Slf4j
@Component
public class ReactAgentConversationAdapter implements ConversationAgent {

    private static final String AGENT_NAME = "youyu-ai-chat";

    /** 单次用户提问内最多允许的模型迭代次数：当前无工具，一轮一次；接入工具后按需调大（不是会话轮数上限） */
    private static final int MAX_MODEL_CALLS_PER_RUN = 1;

    private static final String STATE_MESSAGES_KEY = "messages";

    /** 会话摘要默认提示词：保留会继续用到的信息，输出中文分点摘要 */
    private static final String SUMMARY_PROMPT = """
            你负责把下面的历史对话压缩成一份简明摘要，供后续对话继续使用。
            要求：
            1. 保留用户身份/背景、关注点与明确要求，保留已确认的结论、关键事实、数字、编号、商品ID等；
            2. 记录尚未解决的问题和后续待办；
            3. 只输出摘要内容，用中文分点表述，不要编造未出现的信息，不要输出无关说明。

            历史对话：
            %s""";

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    @Resource
    private BaseCheckpointSaver checkpointSaver;

    /** 每个会话保留的检查点条数：状态只增不减，必须限制保留数 */
    @Value("${youyu.ai.conversation.checkpoints-retained:1}")
    private int checkpointsRetained = 1;

    private final Cache<AgentKey, ReactAgent> agents = Caffeine.newBuilder()
            .maximumSize(64)
            .expireAfterAccess(Duration.ofMinutes(30))
            .build();

    @Override
    public ChatRunResult stream(ChatRunRequest request, Consumer<ChatStreamEvent> onEvent) {
        AiProviderConfig primary = providerCatalog.require(request.target().providerCode());
        String threadId = ConversationAgent.threadId(request.userId(), request.conversationId());
        try {
            return attempt(primary, request, threadId, onEvent);
        } catch (AiStreamAbortedException e) {
            // 吐过字就不能换提供商：用户已经看到半截，再来一次会出现两段回答
            throw e;
        } catch (RuntimeException primaryFailure) {
            String fallbackCode = request.target().fallbackCode();
            if (!StringUtils.hasText(fallbackCode) || fallbackCode.equals(primary.getProviderCode())) {
                throw primaryFailure;
            }
            AiProviderConfig fallback;
            try {
                fallback = providerCatalog.require(fallbackCode);
            } catch (RuntimeException e) {
                log.warn("降级提供商不可用: {}", fallbackCode);
                throw primaryFailure;
            }
            log.warn("AI 助理主提供商失败，首 token 前切降级: primary={} fallback={}",
                    primary.getProviderCode(), fallbackCode);
            return attempt(fallback, request, threadId, onEvent);
        }
    }

    /**
     * 针对指定提供商执行一轮。首段输出前失败时把 Agent 状态恢复到最后一次成功检查点之前的
     * 消息列表（去掉本轮提问），避免降级重跑时同一提问被追加两次。
     */
    private ChatRunResult attempt(AiProviderConfig config, ChatRunRequest request, String threadId,
                                  Consumer<ChatStreamEvent> onEvent) {
        String model = request.target().modelOrDefault(config.getModel());
        ConversationPolicy policy = request.policy() == null ? ConversationPolicy.defaults() : request.policy();
        ReactAgent agent = agentOf(config, model, request.target().temperature(), request.target().maxTokens(), policy);
        CompiledGraph graph = agent.getAndCompileGraph();
        Optional<List<Message>> messagesBeforeTurn = messagesOf(graph, threadId);
        SummaryUsageTracker summaryUsage = new SummaryUsageTracker();
        RunnableConfig runConfig = runConfigOf(threadId, request, summaryUsage);
        AttemptCapture capture = new AttemptCapture(onEvent);
        long[] fluxCompletedAt = {0L};
        long streamStartedAt = System.currentTimeMillis();
        try {
            Flux<NodeOutput> outputs = agent.stream(List.of(new UserMessage(request.question())), runConfig);
            // Reactor timeout 是相邻信号之间的超时（以及首信号超时），不是整次调用总时长；
            // 整体请求超时由 ClientOptions.timeout(Duration) 设置为 Timeout.request 保证。
            outputs.timeout(Duration.ofMillis(config.getTimeoutMs()))
                    .doOnNext(capture::accept)
                    .doOnComplete(() -> fluxCompletedAt[0] = System.currentTimeMillis())
                    .blockLast();
        } catch (GraphRunnerException e) {
            // 仅兜底 agent.stream 同步初始化异常；当前 SAA 实现返回 Flux 前不会抛该异常，
            // 同步抛出时尚未进入模型输出，capture 必为空。
            restoreState(graph, runConfig, messagesBeforeTurn, null, null);
            throw new IllegalStateException("AI 会话执行失败: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            ChatRunMeta meta = metaOf(config, model, capture, summaryUsage);
            if (capture.hasAnswer()) {
                restoreState(graph, runConfig, messagesBeforeTurn, request.question(), capture.answer());
                throw new AiStreamAbortedException(capture.answer(), meta, e);
            }
            restoreState(graph, runConfig, messagesBeforeTurn, null, null);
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
        return new ChatRunResult(capture.answer(), metaOf(config, model, capture, summaryUsage));
    }

    private ChatRunMeta metaOf(AiProviderConfig config, String model, AttemptCapture capture,
                               SummaryUsageTracker summaryUsage) {
        return new ChatRunMeta(config.getProviderCode(), model, config.getInputPricePer1k(),
                config.getOutputPricePer1k(),
                capture.promptTokens() + summaryUsage.promptTokens(),
                capture.completionTokens() + summaryUsage.completionTokens());
    }

    private RunnableConfig runConfigOf(String threadId, ChatRunRequest request, SummaryUsageTracker summaryUsage) {
        RunnableConfig.Builder builder = RunnableConfig.builder()
                .threadId(threadId)
                .checkpointsNumRetained(checkpointsRetained)
                .addMetadata(RequestContextInterceptor.CONTEXT_SYSTEM_PROMPT, request.systemPrompt())
                .addMetadata(ConversationSummaryHook.SUMMARY_USAGE_TRACKER, summaryUsage);
        if (request.productId() != null) {
            builder.addMetadata(RequestContextInterceptor.CONTEXT_PRODUCT_ID, request.productId().toString());
        }
        return builder.build();
    }

    private ReactAgent agentOf(AiProviderConfig config, String model, Double temperature, Integer maxTokens,
                               ConversationPolicy policy) {
        AgentKey key = new AgentKey(config.getProviderCode(), config.getConfigVersion(), model, temperature, maxTokens,
                policy);
        return agents.get(key, k -> buildAgent(config, model, temperature, maxTokens, policy));
    }

    private ReactAgent buildAgent(AiProviderConfig config, String model, Double temperature, Integer maxTokens,
                                  ConversationPolicy policy) {
        ToolCallingChatOptions.Builder<?> options = ToolCallingChatOptions.builder().model(model);
        if (temperature != null) {
            options.temperature(temperature);
        }
        if (maxTokens != null) {
            options.maxTokens(maxTokens);
        }
        List<Hook> hooks = new ArrayList<>();
        if (policy.summaryEnabled()) {
            SummaryChatModel summaryModel = new SummaryChatModel(chatClientRegistry.chatModelOf(config), model);
            hooks.add(new ConversationSummaryHook(summaryModel, policy.summaryTriggerTokens(),
                    policy.summaryKeepMessages(), policy.summaryCharsPerToken(), SUMMARY_PROMPT));
        }
        hooks.add(ModelCallLimitHook.builder()
                .runLimit(MAX_MODEL_CALLS_PER_RUN)
                .exitBehavior(ModelCallLimitHook.ExitBehavior.ERROR)
                .build());
        log.info("构建 AI 会话 Agent: provider={}, model={}, temperature={}, maxTokens={}, policy={}",
                config.getProviderCode(), model, temperature, maxTokens, policy);
        return ReactAgent.builder()
                .name(AGENT_NAME)
                .chatClient(chatClientRegistry.clientOf(config))
                .interceptors(List.of(
                        // 第一个是链的最外层：先识别同步异常兜底响应，再处理请求态上下文与窗口
                        new SyncFailureGuardInterceptor(),
                        new RequestContextInterceptor(options.build()),
                        new ContextWindowInterceptor(policy.contextMessages())))
                .hooks(hooks)
                .saver(checkpointSaver)
                .stateSerializer(new SpringAIStateSerializer())
                .build();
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
                              Optional<List<Message>> messagesBeforeTurn, String question, String partialAnswer) {
        if (messagesBeforeTurn.isEmpty()) {
            return;
        }
        try {
            List<Message> repaired = new ArrayList<>(messagesBeforeTurn.get());
            if (question != null) {
                repaired.add(new UserMessage(question));
                repaired.add(new AssistantMessage(partialAnswer));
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