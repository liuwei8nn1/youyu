package com.youyu.ai.domain.model;

/**
 * AI 调用场景。
 * <p>
 * {@link #DEFAULT} 兜底、{@link #PRODUCT_DESC} 商品文案、{@link #PRODUCT_QA} 用户端商城助理问答、
 * {@link #KNOWLEDGE_PLAN} 知识库检索规划。
 * 摘要压缩直接复用会话当前模型，不走场景路由，因此没有单独场景。新增场景要同时改这里和 {@code yy_ai_scene_route} 的 scene_code。
 */
public enum AiScene {

    /** 兜底场景：没有专门路由的调用都走它 */
    DEFAULT("DEFAULT"),

    /** 商品文案（润色 / 生成） */
    PRODUCT_DESC("PRODUCT_DESC"),

    /** 用户端商城助理问答（SSE） */
    PRODUCT_QA("PRODUCT_QA"),

    /** 知识库检索规划（意图判断 / 查询改写 / 关键词抽取） */
    KNOWLEDGE_PLAN("KNOWLEDGE_PLAN");

    private final String code;

    AiScene(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    /**
     * 按编码反查场景；未知编码返回 {@code null}（管理端用它拒绝乱填的场景）。
     */
    public static AiScene of(String code) {
        if (code == null) {
            return null;
        }
        for (AiScene scene : values()) {
            if (scene.code.equalsIgnoreCase(code)) {
                return scene;
            }
        }
        return null;
    }

    /**
     * 展示名：未登记的场景原样返回编码，方便从页面上一眼看出漏配。
     */
    public static String displayNameOf(String code) {
        AiScene scene = of(code);
        if (scene == null) {
            return code;
        }
        return switch (scene) {
            case DEFAULT -> "默认兜底";
            case PRODUCT_DESC -> "商品文案";
            case PRODUCT_QA -> "商城助理问答";
            case KNOWLEDGE_PLAN -> "知识库检索规划";
        };
    }
}
