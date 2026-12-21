package com.youyu.ai.domain.service.knowledge;

import com.youyu.ai.domain.service.knowledge.KnowledgeIntentRouter.Intent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 意图路由（纯规则）：四类词典、继承上一轮政策意图、开关退化。
 */
class KnowledgeIntentRouterTest {

    @Test
    @DisplayName("政策词命中即 POLICY")
    void policyKeyword() {
        assertEquals(Intent.POLICY, KnowledgeIntentRouter.route("生鲜能退吗", List.of(), true));
        assertEquals(Intent.POLICY, KnowledgeIntentRouter.route("运费怎么算", List.of(), true));
        assertTrue(Intent.POLICY.requiresRetrieval());
        assertTrue(Intent.POLICY.policyScoped());
    }

    @Test
    @DisplayName("无政策词时订单 / 商品 / 问候分别不检索")
    void skipIntents() {
        assertEquals(Intent.ORDER, KnowledgeIntentRouter.route("我的订单到哪了", List.of(), true));
        assertEquals(Intent.PRODUCT, KnowledgeIntentRouter.route("这个多少钱", List.of(), true));
        assertEquals(Intent.CHITCHAT, KnowledgeIntentRouter.route("你好呀", List.of(), true));
        for (Intent intent : List.of(Intent.ORDER, Intent.PRODUCT, Intent.CHITCHAT)) {
            assertFalse(intent.requiresRetrieval(), intent.name());
            assertFalse(intent.policyScoped(), intent.name());
        }
    }

    @Test
    @DisplayName("判不准一律检索")
    void unknownRetrieves() {
        assertEquals(Intent.UNKNOWN, KnowledgeIntentRouter.route("这个怎么样", List.of(), true));
        assertTrue(Intent.UNKNOWN.requiresRetrieval());
    }

    @Test
    @DisplayName("继承上一轮政策意图：短追问按政策处理，长问题不继承")
    void inheritsPreviousPolicyForShortFollowUp() {
        List<String> previous = List.of("退货政策是什么");
        assertEquals(Intent.POLICY, KnowledgeIntentRouter.route("那物流呢", previous, true),
                "短追问继承政策意图（不继承片段）");
        assertEquals(Intent.PRODUCT, KnowledgeIntentRouter.route("多少钱", previous, true),
                "没有指代词、也不是问句结尾，按商品处理");
        assertEquals(Intent.POLICY, KnowledgeIntentRouter.route("这个商品大概是多久能发货呢请问一下", previous, true),
                "政策词优先，无需继承");
    }

    @Test
    @DisplayName("上一轮不是政策类时不继承")
    void doesNotInheritNonPolicy() {
        assertEquals(Intent.ORDER, KnowledgeIntentRouter.route("那物流呢", List.of("我的订单到哪了"), true));
    }

    @Test
    @DisplayName("关闭开关退化为每轮都检索")
    void disabledAlwaysRetrieves() {
        assertEquals(Intent.UNKNOWN, KnowledgeIntentRouter.route("你好", List.of(), false));
        assertTrue(KnowledgeIntentRouter.route("你好", List.of(), false).requiresRetrieval());
    }

    @Test
    @DisplayName("空问题不检索配置读取也不抛异常")
    void blankQuestion() {
        assertEquals(Intent.UNKNOWN, KnowledgeIntentRouter.route(null, List.of(), true));
        assertEquals(Intent.UNKNOWN, KnowledgeIntentRouter.route("   ", List.of(), true));
    }
}
