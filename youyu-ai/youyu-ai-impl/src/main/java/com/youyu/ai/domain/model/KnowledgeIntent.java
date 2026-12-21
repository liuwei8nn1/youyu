package com.youyu.ai.domain.model;

/**
 * 知识库检索意图：由 LLM 规划器判定，用于决定回答规则口径（政策类需要依据片段回答）。
 */
public enum KnowledgeIntent {

    /** 平台政策 / 规则 / 时效 / 退换 / 优惠类问题 */
    POLICY,
    /** 用户本人订单 / 物流 / 发货进度类问题 */
    ORDER,
    /** 商品价格 / 库存 / 规格属性类问题 */
    PRODUCT,
    /** 问候 / 闲聊 */
    CHITCHAT,
    /** 无法明确归类的问题（保守按政策口径） */
    UNKNOWN;

    /**
     * 是否按政策口径回答：政策类与无法判断的问题需要依据片段，避免编造政策参数。
     */
    public boolean policyScoped() {
        return this == POLICY || this == UNKNOWN;
    }

    /**
     * 解析模型输出：大小写不敏感，未知 / 空值回落 {@link #UNKNOWN}。
     */
    public static KnowledgeIntent of(String value) {
        if (value == null || value.isBlank()) {
            return UNKNOWN;
        }
        String normalized = value.trim();
        for (KnowledgeIntent intent : values()) {
            if (intent.name().equalsIgnoreCase(normalized)) {
                return intent;
            }
        }
        return UNKNOWN;
    }
}
