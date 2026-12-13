package com.youyu.ai.domain.model;

/**
 * AI 调用场景。
 * <p>
 * 一期只上两个：{@link #DEFAULT} 是兜底，{@link #PRODUCT_DESC} 给商品文案；
 * 新增场景要同时改这里和 {@code yy_ai_scene_route} 的 scene_code，避免字符串散落。
 */
public enum AiScene {

    /** 兜底场景：没有专门路由的调用都走它 */
    DEFAULT("DEFAULT"),

    /** 商品文案（润色 / 生成） */
    PRODUCT_DESC("PRODUCT_DESC");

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
        };
    }
}
