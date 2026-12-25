package com.youyu.ai.domain.model;

/**
 * 场景解析结果：用哪个提供商、覆盖哪些参数。
 * <p>
 * {@code providerCode} 为空表示走「默认提供商」；{@code model}/{@code temperature}/{@code maxTokens}
 * 为空表示用提供商自己的默认值；{@code fallbackCode} 仅自动模式（未显式选模型）在首 token 前允许一次降级。
 *
 * @param providerCode 主提供商编码；为空表示默认提供商
 * @param model        场景覆盖模型编码；为空表示用提供商默认模型
 * @param temperature  温度覆盖；为空表示用模型/提供商默认值
 * @param maxTokens    最大输出 token 覆盖；为空表示用默认值
 * @param fallbackCode 首 token 前可降级的备选提供商编码；为空表示不降级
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

    /** 实际执行模型：场景覆盖优先，未覆盖用提供商默认模型 */
    public String modelOrDefault(String providerModel) {
        return model != null && !model.isBlank() ? model : providerModel;
    }
}
