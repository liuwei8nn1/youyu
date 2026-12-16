package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.agent.hook.HookPosition;
import com.alibaba.cloud.ai.graph.agent.hook.HookPositions;
import com.alibaba.cloud.ai.graph.agent.hook.JumpTo;
import com.alibaba.cloud.ai.graph.agent.hook.TokenCounter;
import com.alibaba.cloud.ai.graph.agent.hook.messages.AgentCommand;
import com.alibaba.cloud.ai.graph.agent.hook.messages.MessagesModelHook;
import com.alibaba.cloud.ai.graph.agent.hook.summarization.SummarizationHook;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 会话摘要压缩 Hook：委托 Spring AI Alibaba 的 {@link SummarizationHook} 完成压缩，
 * 只在它的基础上补三件生产必需的保护/修正：
 * <ol>
 *   <li><b>失败不丢历史</b>：SAA 摘要失败时会把「Summary generation failed: ...」当摘要写回并永久裁掉旧消息；
 *       这里通过 {@link SummaryChatModel} 标记失败，失败/异常时返回原消息列表，状态保持不动。</li>
 *   <li><b>按整轮对齐保留边界</b>：SAA 按消息条数切，可能落在 AssistantMessage 上（丢掉问题留下孤立回答）；
 *       这里把保留条数上调到最近的 UserMessage 起头，保证最近几轮是完整问答。</li>
 *   <li><b>统计摘要用量</b>：摘要调用消耗的 token 记入本轮 {@code ChatRunMeta}。</li>
 * </ol>
 * 触发条件与 SAA 一致：累计估算 token ≥ 阈值且可安全裁剪（且至少有可摘要的旧消息）。
 * 压缩后的状态形态：{@code [首条 UserMessage, SystemMessage("## Previous conversation summary:\n摘要"), ...最近几轮]}。
 */
@Slf4j
@HookPositions({HookPosition.BEFORE_MODEL})
class ConversationSummaryHook extends MessagesModelHook {

    /** 摘要 SystemMessage 前缀，与 SAA 默认值保持一致，供请求拦截器识别并折叠进系统提示 */
    static final String SUMMARY_PREFIX = "## Previous conversation summary:";

    /** RunnableConfig metadata 键：本轮摘要 usage 与失败标记 */
    static final String SUMMARY_USAGE_TRACKER = "ai.chat.summaryUsage";

    private static final String SUMMARY_NAME = "ConversationSummarization";

    private final SummaryChatModel model;
    private final int maxTokensBeforeSummary;
    private final int messagesToKeep;
    private final TokenCounter tokenCounter;
    private final String summaryPrompt;
    private final boolean keepFirstUserMessage;

    ConversationSummaryHook(SummaryChatModel model, int maxTokensBeforeSummary, int keepMessages,
                            int charsPerToken, String summaryPrompt) {
        this.model = model;
        this.maxTokensBeforeSummary = maxTokensBeforeSummary;
        this.messagesToKeep = Math.max(1, keepMessages);
        this.tokenCounter = TokenCounter.approximateMsgCounter(Math.max(1, charsPerToken));
        this.summaryPrompt = summaryPrompt;
        this.keepFirstUserMessage = true;
    }

    @Override
    public String getName() {
        return SUMMARY_NAME;
    }

    @Override
    public List<JumpTo> canJumpTo() {
        return List.of();
    }

    @Override
    public AgentCommand beforeModel(List<Message> previousMessages, RunnableConfig config) {
        if (previousMessages == null) {
            return new AgentCommand(List.of());
        }
        // 至少要多出 1 条可摘要的非首条消息，否则 SAA 会切出空摘要（只保留首条提问 + 无意义摘要）
        if (previousMessages.size() < messagesToKeep + 2) {
            return new AgentCommand(previousMessages);
        }
        if (tokenCounter.countTokens(previousMessages) < maxTokensBeforeSummary) {
            return new AgentCommand(previousMessages);
        }

        SummaryUsageTracker tracker = trackerOf(config);
        model.bind(tracker);
        tracker.clearFailure();
        try {
            SummarizationHook delegate = SummarizationHook.builder()
                    .model(model)
                    .maxTokensBeforeSummary(maxTokensBeforeSummary)
                    .messagesToKeep(alignedKeep(previousMessages))
                    .keepFirstUserMessage(keepFirstUserMessage)
                    .tokenCounter(tokenCounter)
                    .summaryPrompt(summaryPrompt)
                    .summaryPrefix(SUMMARY_PREFIX)
                    .build();
            AgentCommand command = delegate.beforeModel(previousMessages, config);
            if (tracker.summaryFailed()) {
                log.warn("会话摘要生成失败，保留原历史不压缩: threadId={}", threadIdOf(config));
                return new AgentCommand(previousMessages);
            }
            return command;
        } catch (RuntimeException e) {
            log.warn("会话摘要执行异常，保留原历史不压缩: threadId={}", threadIdOf(config), e);
            return new AgentCommand(previousMessages);
        } finally {
            model.unbind();
        }
    }

    /**
     * SAA 的裁剪位置是 {@code size - messagesToKeep}，可能落在 AssistantMessage 上；
     * 向前找到最近的 UserMessage 作为裁剪点（保留条数相应变大），让最近几轮从完整提问起头。
     */
    private int alignedKeep(List<Message> messages) {
        int size = messages.size();
        int targetCutoff = size - messagesToKeep;
        if (targetCutoff <= 1) {
            return messagesToKeep;
        }
        int cutoff = targetCutoff;
        while (cutoff > 1 && !(messages.get(cutoff) instanceof UserMessage)) {
            cutoff--;
        }
        if (cutoff <= 1) {
            return messagesToKeep;
        }
        return size - cutoff;
    }

    private static SummaryUsageTracker trackerOf(RunnableConfig config) {
        if (config == null) {
            return new SummaryUsageTracker();
        }
        return config.metadata(SUMMARY_USAGE_TRACKER)
                .filter(SummaryUsageTracker.class::isInstance)
                .map(SummaryUsageTracker.class::cast)
                .orElseGet(SummaryUsageTracker::new);
    }

    private static String threadIdOf(RunnableConfig config) {
        if (config == null) {
            return "";
        }
        return config.threadId().orElse("");
    }

    /** 判断一条消息是否为摘要 SystemMessage（供请求拦截器折叠进系统提示、窗口拦截器识别） */
    static boolean isSummaryMessage(Message message) {
        return message instanceof SystemMessage systemMessage
                && StringUtils.hasText(systemMessage.getText())
                && systemMessage.getText().startsWith(SUMMARY_PREFIX);
    }
}