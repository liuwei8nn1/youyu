package com.youyu.ai.domain.model;

/**
 * 场景路由解析结果：只包含场景配置的模型引用与参数覆盖，尚未加载模型/提供商配置。
 *
 * @param modelId     场景指定模型 ID；为空表示场景未配置路由
 * @param temperature 场景温度覆盖
 * @param maxTokens   场景最大输出 token 覆盖
 */
public record SceneRouteTarget(Long modelId, Double temperature, Integer maxTokens) {

    private static final SceneRouteTarget EMPTY = new SceneRouteTarget(null, null, null);

    public static SceneRouteTarget empty() {
        return EMPTY;
    }

    public boolean configured() {
        return modelId != null;
    }
}