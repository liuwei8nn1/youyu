package com.youyu.ai.domain.model;

/**
 * 场景解析结果：用哪个提供商、覆盖哪些参数。
 * <p>
 * {@code providerCode} 为空表示走「默认提供商」；{@code model}/{@code temperature}/{@code maxTokens}
 * 为空表示用提供商自己的默认值；{@code fallbackCode} 预留给降级链路。
 */
public record ChatTarget(String providerCode, String model, Double temperature, Integer maxTokens,
                         String fallbackCode) {

    private static final ChatTarget EMPTY = new ChatTarget(null, null, null, null, null);

    /**
     * 场景完全没有配置路由时的空目标：全部走默认
     */
    public static ChatTarget empty() {
        return EMPTY;
    }
}
