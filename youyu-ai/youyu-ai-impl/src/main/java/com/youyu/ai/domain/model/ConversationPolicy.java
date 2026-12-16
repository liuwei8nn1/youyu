package com.youyu.ai.domain.model;

/**
 * 一次会话执行的上下文/摘要策略（来自所选模型配置）。
 * <p>
 * 不同模型上下文窗口不同，因此这些参数按模型配置落库，随请求传入会话适配层，
 * 并作为 Agent 缓存键的一部分（配置版本或策略值变化会重建 Agent）。
 *
 * @param contextMessages      每次模型请求保留的历史消息条数兜底上限（0 表示不做条数上限）
 * @param summaryEnabled       是否启用状态级摘要压缩
 * @param summaryTriggerTokens 摘要触发阈值（估算 token）
 * @param summaryKeepMessages  摘要时保留的最近消息条数
 * @param summaryCharsPerToken 估算 token 的字符/token 比值
 */
public record ConversationPolicy(int contextMessages, boolean summaryEnabled, int summaryTriggerTokens,
                                 int summaryKeepMessages, int summaryCharsPerToken) {

    public static ConversationPolicy defaults() {
        return new ConversationPolicy(AiModelConfig.DEFAULT_CONTEXT_MESSAGES, true,
                AiModelConfig.DEFAULT_SUMMARY_TRIGGER_TOKENS, AiModelConfig.DEFAULT_SUMMARY_KEEP_MESSAGES,
                AiModelConfig.DEFAULT_SUMMARY_CHARS_PER_TOKEN);
    }

    public static ConversationPolicy of(AiModelConfig model) {
        if (model == null) {
            return defaults();
        }
        return new ConversationPolicy(model.getContextMessages(), model.isSummaryEnabled(),
                model.getSummaryTriggerTokens(), model.getSummaryKeepMessages(),
                model.getSummaryCharsPerToken());
    }
}