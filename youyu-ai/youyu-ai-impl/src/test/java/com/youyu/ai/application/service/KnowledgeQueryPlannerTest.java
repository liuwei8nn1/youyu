package com.youyu.ai.application.service;

import com.youyu.ai.domain.model.AiCallContext;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiModelConfig;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.ChatHistoryTurn;
import com.youyu.ai.domain.model.KnowledgeCatalog;
import com.youyu.ai.domain.model.KnowledgeIntent;
import com.youyu.ai.domain.model.KnowledgeRetrievalPlan;
import com.youyu.ai.domain.model.SceneRouteTarget;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.service.ModelSelectionService;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.ai.support.MockChatModel;
import com.youyu.ai.support.RecordingCallRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 检索规划器（不联网）：场景路由 → ChatClient → JSON 解析与归一化 → 账本。
 */
class KnowledgeQueryPlannerTest {

    @Test
    @DisplayName("解析规划 JSON：意图、需检索、改写查询与关键词归一化，并记录成功账本")
    void parsesPlanAndRecordsLedger() {
        MockChatModel model = new MockChatModel("""
                ```json
                {"intent":"POLICY","needRetrieval":true,"rewrittenQuery":" 生鲜类商品是否支持七天无理由退货 ",
                 "keywords":["生鲜"," 退货 ","生鲜","","退货"]}
                ```""", 120, 30);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        KnowledgeQueryPlanner planner = planner(model, ledger,
                route("KNOWLEDGE_PLAN", 7L, 0.1, 256));

        AiCallContext context = AiCallContext.of(55L, 7001L);
        KnowledgeRetrievalPlan plan = planner.plan(1001L, context, "那生鲜呢",
                List.of(new ChatHistoryTurn("退货政策是什么", "上一轮助手回答")), KnowledgeCatalog.EMPTY);

        assertEquals(KnowledgeIntent.POLICY, plan.intent());
        assertTrue(plan.needRetrieval());
        assertTrue(plan.policyScoped());
        assertEquals("生鲜类商品是否支持七天无理由退货", plan.rewrittenQuery());
        assertEquals(List.of("生鲜", "退货"), plan.keywords());

        String prompt = model.getLastPrompt().getInstructions().get(0).getText();
        assertTrue(prompt.contains("用户：退货政策是什么"), "上一轮提问要进规划提示词");
        assertTrue(prompt.contains("助手：上一轮助手回答"), "上一轮回答也要进规划提示词");
        assertTrue(prompt.contains("当前问题：\n那生鲜呢"), prompt);
        ChatOptions options = model.getLastPrompt().getOptions();
        assertEquals("plan-model", options.getModel());
        assertEquals(0.1, options.getTemperature());
        assertEquals(256, options.getMaxTokens());

        AiCallRecord record = ledger.single();
        assertEquals("KNOWLEDGE_PLAN", record.getSceneCode());
        assertEquals("plan", record.getCallType());
        assertEquals("mock", record.getProviderCode());
        assertEquals("plan-model", record.getModel());
        assertEquals(Long.valueOf(1001L), record.getUserId());
        assertEquals(55L, record.getConversationId());
        assertEquals(7001L, record.getTurnId());
        assertTrue(record.isSuccess());
        assertEquals(150, record.totalTokens());
    }

    @Test
    @DisplayName("规划不检索：清空改写查询与关键词，并回落到排序第一的启用模型")
    void needRetrievalFalseClearsQueryAndFallsBackToFirstEnabledModel() {
        MockChatModel model = new MockChatModel(
                "{\"intent\":\"ORDER\",\"needRetrieval\":false,\"rewrittenQuery\":\"不该保留\",\"keywords\":[\"不该保留\"]}",
                10, 5);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        KnowledgeQueryPlanner planner = planner(model, ledger, null);

        KnowledgeRetrievalPlan plan = planner.plan(null, AiCallContext.NONE, "我的订单到哪了", List.of(),
                KnowledgeCatalog.EMPTY);

        assertEquals(KnowledgeIntent.ORDER, plan.intent());
        assertFalse(plan.needRetrieval());
        assertFalse(plan.policyScoped());
        assertEquals("", plan.rewrittenQuery());
        assertTrue(plan.keywords().isEmpty());
        assertEquals("base-model", model.getLastPrompt().getOptions().getModel(), "无专用路由时取排序第一的启用模型");
        assertNull(model.getLastPrompt().getOptions().getTemperature(), "场景路由未配置温度时不下发 temperature");
        assertTrue(ledger.single().isSuccess());
    }

    @Test
    @DisplayName("输出无法解析：记录调用成功账本后抛异常，由调用方降级")
    void invalidOutputThrowsAfterRecordingSuccessLedger() {
        MockChatModel model = new MockChatModel("这不是 JSON", 8, 4);
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        KnowledgeQueryPlanner planner = planner(model, ledger, route("KNOWLEDGE_PLAN", 1L, null, null));

        assertThrows(RuntimeException.class,
                () -> planner.plan(1001L, AiCallContext.NONE, "运费怎么算", List.of(), KnowledgeCatalog.EMPTY));
        assertTrue(ledger.single().isSuccess(), "模型调用本身成功，仍按实际消耗记账");
    }

    @Test
    @DisplayName("需要检索但缺少改写查询：按无效输出处理")
    void missingRewrittenQueryIsInvalid() {
        MockChatModel model = new MockChatModel(
                "{\"intent\":\"POLICY\",\"needRetrieval\":true,\"rewrittenQuery\":\"  \",\"keywords\":[]}", 8, 4);
        KnowledgeQueryPlanner planner = planner(model, new RecordingCallRecordRepository(),
                route("KNOWLEDGE_PLAN", 1L, null, null));

        assertThrows(IllegalStateException.class,
                () -> planner.plan(1001L, AiCallContext.NONE, "运费怎么算", List.of(), KnowledgeCatalog.EMPTY));
    }

    @Test
    @DisplayName("模型调用失败：记录失败账本并原样抛出")
    void modelFailureRecordsFailureAndRethrows() {
        MockChatModel model = MockChatModel.failing(new IllegalStateException("timeout"));
        RecordingCallRecordRepository ledger = new RecordingCallRecordRepository();
        KnowledgeQueryPlanner planner = planner(model, ledger, route("KNOWLEDGE_PLAN", 1L, null, null));

        assertThrows(IllegalStateException.class,
                () -> planner.plan(1001L, AiCallContext.NONE, "运费怎么算", List.of(), KnowledgeCatalog.EMPTY));

        AiCallRecord record = ledger.single();
        assertFalse(record.isSuccess());
        assertEquals("IllegalStateException", record.getErrorCode());
        assertEquals(0, record.totalTokens());
    }

    @Test
    @DisplayName("可检索知识库清单进入规划提示：带库名、说明与资料标题；空清单提示无可用库")
    void accessibleCatalogIsRenderedIntoPlannerPrompt() {
        MockChatModel model = new MockChatModel(
                "{\"intent\":\"POLICY\",\"needRetrieval\":true,\"rewrittenQuery\":\"生鲜退货规则\",\"keywords\":[\"生鲜\"]}",
                20, 10);
        KnowledgeQueryPlanner planner = planner(model, new RecordingCallRecordRepository(), null);
        KnowledgeCatalog catalog = new KnowledgeCatalog(List.of(
                new KnowledgeCatalog.Entry(10L, "平台政策库", "发货、退换与秒杀规则", List.of("退换货规则", "秒杀活动说明")),
                new KnowledgeCatalog.Entry(11L, "客服话术库", null, List.of())));

        planner.plan(1001L, AiCallContext.NONE, "生鲜能退吗", List.of(), catalog);

        String prompt = model.getLastPrompt().getInstructions().get(0).getText();
        assertTrue(prompt.contains("平台政策库"), prompt);
        assertTrue(prompt.contains("发货、退换与秒杀规则"), prompt);
        assertTrue(prompt.contains("《退换货规则》"), prompt);
        assertTrue(prompt.contains("客服话术库"), prompt);
        assertFalse(prompt.contains("（当前没有可检索的知识库）"), prompt);

        // 空清单：明确告诉规划器当前没有可检索知识库
        MockChatModel emptyModel = new MockChatModel(
                "{\"intent\":\"POLICY\",\"needRetrieval\":false,\"rewrittenQuery\":\"\",\"keywords\":[]}", 20, 10);
        KnowledgeQueryPlanner emptyPlanner = planner(emptyModel, new RecordingCallRecordRepository(), null);
        emptyPlanner.plan(1001L, AiCallContext.NONE, "生鲜能退吗", List.of(), KnowledgeCatalog.EMPTY);
        assertTrue(emptyModel.getLastPrompt().getInstructions().get(0).getText()
                .contains("（当前没有可检索的知识库）"));
    }

    private KnowledgeQueryPlanner planner(MockChatModel model, AiCallRecordRepository ledger,
                                          AiSceneRoute sceneRoute) {
        AiProviderConfig config = AiProviderConfig.create("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, 30_000, 2, "CUSTOM", 0, "{}");
        config.setId(1L);
        AiModelConfig baseModel = AiModelConfig.create(AiModelConfig.TYPE_CHAT, 1L, "base-model", "基础模型",
                true, 32000, 20, 10, true, 1000, 6, 2, null, 150, 600, null, 0, 100, "{}");
        baseModel.setId(1L);
        AiModelConfig planModel = AiModelConfig.create(AiModelConfig.TYPE_CHAT, 1L, "plan-model", "规划模型",
                true, 32000, 20, 10, true, 1000, 6, 2, null, 150, 600, null, 0, 100, "{}");
        planModel.setId(7L);

        ModelSelectionService selection = mock(ModelSelectionService.class);
        when(selection.resolveRoute(AiScene.KNOWLEDGE_PLAN)).thenAnswer(inv -> sceneRoute == null
                ? SceneRouteTarget.empty()
                : new SceneRouteTarget(sceneRoute.getModelId(),
                sceneRoute.getTemperature(), sceneRoute.getMaxTokens()));
        when(selection.resolveScene(any())).thenAnswer(inv -> {
            boolean override = sceneRoute != null && Long.valueOf(7L).equals(sceneRoute.getModelId());
            return new ModelSelectionService.ResolvedModel(override ? planModel : baseModel, config);
        });

        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenReturn(ChatClient.create(model));

        KnowledgeQueryPlanner planner = new KnowledgeQueryPlanner();
        ReflectionTestUtils.setField(planner, "modelSelectionService", selection);
        ReflectionTestUtils.setField(planner, "chatClientRegistry", registry);
        ReflectionTestUtils.setField(planner, "callRecordRepository", ledger);
        ReflectionTestUtils.setField(planner, "logContent", false);
        ReflectionTestUtils.setField(planner, "contentMaxLength", 2000);
        return planner;
    }

    private AiSceneRoute route(String scene, Long modelId, Double temperature, Integer maxTokens) {
        return AiSceneRoute.restore(scene, modelId, temperature, maxTokens, null, 1L);
    }
}
