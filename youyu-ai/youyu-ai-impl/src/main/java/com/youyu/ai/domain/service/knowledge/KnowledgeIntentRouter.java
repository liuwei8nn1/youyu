package com.youyu.ai.domain.service.knowledge;

import java.util.List;

/**
 * 知识库意图路由（纯规则，不调模型）：决定本轮要不要检索。
 * <p>
 * 词典写死在代码里，改词要发版，换来的是「零额外调用、首字不变慢」与可单测；
 * 判不准一律检索：漏检索会答错或幻觉，多检索只多几百毫秒与一次 embedding。
 * 判定顺序命中即停：政策词 → 继承上一轮政策意图（短追问）→ 订单词 → 商品价量词 → 纯问候 → 兜底。
 */
public final class KnowledgeIntentRouter {

    /** 本轮意图：POLICY / UNKNOWN 检索，ORDER / PRODUCT / CHITCHAT 跳过 */
    public enum Intent {

        /** 平台政策 / 规则类：必须检索，没查到只能回固定文案 */
        POLICY,
        /** 订单类：按订单摘要回答，不查政策库 */
        ORDER,
        /** 商品价量 / 参数类：按商品锚点回答，不查政策库 */
        PRODUCT,
        /** 纯问候：不检索 */
        CHITCHAT,
        /** 判不准：保守检索 */
        UNKNOWN;

        /** 是否需要检索（保守：判不准也检索） */
        public boolean requiresRetrieval() {
            return this == POLICY || this == UNKNOWN;
        }

        /**
         * 是否按政策口径回答：是则注入政策回答规则（依据片段 / 无依据兜底），
         * 否则只保留订单与商品规则，避免模型对订单 / 商品问题也回「没查到」。
         */
        public boolean policyScoped() {
            return this == POLICY || this == UNKNOWN;
        }
    }

    /** 政策词典：命中即 POLICY（顺序 1） */
    private static final List<String> POLICY_KEYWORDS = List.of(
            "退换", "退货", "换货", "退款", "运费", "包邮", "配送", "发货", "时效", "多久到",
            "优惠", "折扣", "叠加", "满减", "发票", "无理由", "保修", "质保", "售后", "秒杀", "限购");

    /** 订单词典：无政策词时命中即 ORDER（顺序 3） */
    private static final List<String> ORDER_KEYWORDS = List.of(
            "我的订单", "订单号", "物流", "到哪了", "发货了吗");

    /** 商品价量词典：无政策词时命中即 PRODUCT（顺序 4） */
    private static final List<String> PRODUCT_KEYWORDS = List.of(
            "多少钱", "有货", "库存", "规格", "参数", "颜色");

    /** 问候词典：整句很短且命中才判 CHITCHAT（顺序 5） */
    private static final List<String> CHITCHAT_KEYWORDS = List.of(
            "你好", "您好", "谢谢", "在吗", "再见", "早上好", "晚上好");

    /** 短追问字符上限：超过就不算追问，而是新问题 */
    private static final int SHORT_FOLLOW_UP_CHARS = 20;

    /** 纯问候字符上限 */
    private static final int CHITCHAT_MAX_CHARS = 6;

    /** 追问提示词：出现任一即视为承接上一轮 */
    private static final List<String> FOLLOW_UP_MARKERS = List.of("那", "这", "它", "还有", "呢");

    private KnowledgeIntentRouter() {
    }

    /**
     * 判定本轮意图。
     *
     * @param question        本轮用户提问
     * @param recentQuestions 本轮之前的用户提问（最新在前，最多 3 条）；为空表示新会话
     * @param enabled         规则路由开关；关闭时直接返回 {@link Intent#UNKNOWN}，即每轮都检索
     */
    public static Intent route(String question, List<String> recentQuestions, boolean enabled) {
        if (!enabled) {
            return Intent.UNKNOWN;
        }
        String text = normalize(question);
        Intent direct = classify(text);
        if (direct == Intent.POLICY) {
            return Intent.POLICY;
        }
        // 继承只继承意图，不复用上一轮片段：「那生鲜呢」与「退货政策是什么」需要的片段不同
        if (isShortFollowUp(text) && !recentQuestions.isEmpty()
                && classify(normalize(recentQuestions.get(0))) == Intent.POLICY) {
            return Intent.POLICY;
        }
        return direct;
    }

    /** 单句分类（不含继承）；继承判定上一轮意图时复用同一套规则 */
    private static Intent classify(String text) {
        if (text.isEmpty()) {
            return Intent.UNKNOWN;
        }
        if (containsAny(text, POLICY_KEYWORDS)) {
            return Intent.POLICY;
        }
        if (containsAny(text, ORDER_KEYWORDS)) {
            return Intent.ORDER;
        }
        if (containsAny(text, PRODUCT_KEYWORDS)) {
            return Intent.PRODUCT;
        }
        if (text.length() <= CHITCHAT_MAX_CHARS && containsAny(text, CHITCHAT_KEYWORDS)) {
            return Intent.CHITCHAT;
        }
        return Intent.UNKNOWN;
    }

    /** 短追问：≤20 字且带指代词 / 问候助词，或整句以问号结尾 */
    private static boolean isShortFollowUp(String text) {
        if (text.isEmpty() || text.length() > SHORT_FOLLOW_UP_CHARS) {
            return false;
        }
        if (text.endsWith("？") || text.endsWith("?")) {
            return true;
        }
        return containsAny(text, FOLLOW_UP_MARKERS);
    }

    private static boolean containsAny(String text, List<String> keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String question) {
        return question == null ? "" : question.trim();
    }
}
