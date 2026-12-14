package com.youyu.ai.infrastructure.external.adapter.graph;

/**
 * 会话图的 state 键与运行期约定。
 * <p>
 * 这里只放常量，不放逻辑：键名是图（Graph）与业务层共享的契约，
 * 分散在两侧字符串里最容易改一处漏一处。
 * <p>
 * 取值原则：**state 里只放可序列化的原始值**（字符串 / 数字 / Spring AI 的 Message）。
 * 事件回调这种进程内对象不进 state——它会跟着 checkpoint 一起被序列化，
 * 所以用 {@link StreamSinkRegistry} 按 requestId 在进程内查找。
 */
public final class GraphKeys {

    /** 本轮用户输入 */
    public static final String INPUT = "input";

    /** 历史消息（Spring AI Message 列表），由业务层从库读出后带入 */
    public static final String HISTORY = "history";

    /** 本轮系统提示（含商品锚点） */
    public static final String SYSTEM = "system";

    /** 调用流水号，用于在进程内找到本次的事件回调与对账 */
    public static final String REQUEST_ID = "requestId";

    /** 主提供商编码 */
    public static final String PRIMARY_PROVIDER = "primaryProvider";

    /** 降级提供商编码（可为空） */
    public static final String FALLBACK_PROVIDER = "fallbackProvider";

    /** 本轮模型名（场景覆盖 > 提供商默认） */
    public static final String MODEL = "model";

    /** 本轮温度（可为空） */
    public static final String TEMPERATURE = "temperature";

    /** 本轮最大 token（可为空） */
    public static final String MAX_TOKENS = "maxTokens";

    /** 输出：回答全文 */
    public static final String ANSWER = "answer";

    /** 输出：本轮的提示 token */
    public static final String PROMPT_TOKENS = "promptTokens";

    /** 输出：本轮的补全 token */
    public static final String COMPLETION_TOKENS = "completionTokens";

    /** 输出：实际使用的提供商编码（降级后与主提供商不同） */
    public static final String USED_PROVIDER = "usedProvider";

    /** 图里的唯一节点名 */
    public static final String NODE_ASSISTANT = "assistant";

    /** 检查点 threadId 前缀：一次运行一个 threadId，前缀用于排查时一眼区分业务线程 */
    public static final String THREAD_ID_PREFIX = "ai-chat:";

    private GraphKeys() {
    }

    /** 一次运行对应一个检查点 threadId（跨轮上下文归消息表，threadId 不按会话复用） */
    public static String threadId(String requestId) {
        return THREAD_ID_PREFIX + requestId;
    }
}