package com.youyu.ai.infrastructure.external.adapter.agent;

import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.alibaba.cloud.ai.graph.checkpoint.Checkpoint;
import com.alibaba.cloud.ai.graph.checkpoint.savers.MemorySaver;
import com.alibaba.cloud.ai.graph.serializer.std.SpringAIStateSerializer;
import com.youyu.ai.domain.model.*;
import com.youyu.ai.domain.service.ModelCatalog;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.common.model.Result;
import com.youyu.product.api.client.ProductFeignClient;
import com.youyu.product.api.dto.ProductDetailDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 真实 ReactAgent + MemorySaver + 商品工具 + 模拟模型的工具循环回归测试：
 * 覆盖 SAA 工具节点参数绑定 / 异常处理器 / 拦截器之间的真实行为差异（普通单测 mock 掉框架时发现不了）。
 */
class ToolLoopRegressionTest {

    private static final long USER = 1001L;
    private static final long CONVERSATION_ID = 55L;
    private static final long TURN_ID = 7001L;
    private static final long PRODUCT_ID = 888L;
    private static final String SYSTEM_PROMPT = "你是商城的 AI 助理";

    @Test
    @DisplayName("真实工具循环：空参 / JSON null 归一为 {} 正常执行；非法参数不执行且不泄漏解析异常或 Java 类型")
    void toolLoopNormalizesEmptyArgumentsAndRejectsInvalidOnesWithoutLeak() {
        // 1) {} 正常执行
        Scenario ok = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")), ConversationPolicy.defaults(), true);
        verify(ok.feign, times(1)).getProductDetail(PRODUCT_ID);
        assertTrue(ok.toolResults(0).contains("商品名称"), ok.toolResults(0));
        assertFalse(ok.toolResults(0).contains("工具参数无效"), ok.toolResults(0));

        // 2) JSON null 归一为 {} 后真正进入工具执行（不再是记账归一但执行绑定失败）
        Scenario nullArgs = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "null")),
                ConversationPolicy.defaults(), true);
        verify(nullArgs.feign, times(1)).getProductDetail(PRODUCT_ID);
        assertTrue(nullArgs.toolResults(0).contains("商品名称"), nullArgs.toolResults(0));

        // 3) 非法 JSON 字符串：不调用商品服务，不执行框架绑定，不泄漏 Jackson 异常
        Scenario badString = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "bad-string")),
                ConversationPolicy.defaults(), true);
        verify(badString.feign, times(0)).getProductDetail(anyLong());
        assertTrue(badString.toolResults(0).contains("[工具参数无效]"), badString.toolResults(0));
        assertTrue(joinedModelInputs(badString).contains("[工具参数无效]"), joinedModelInputs(badString));
        assertFalse(joinedModelInputs(badString).contains("[工具执行失败]"), joinedModelInputs(badString));
        assertFalse(joinedModelInputs(badString).contains("Jackson"), joinedModelInputs(badString));
        assertFalse(joinedModelInputs(badString).contains("JsonParseException"), joinedModelInputs(badString));
        assertTrue(modelToolCallArguments(badString).stream().allMatch("{}"::equals),
                "非法无参工具调用进入模型历史应被清理为 {}: " + modelToolCallArguments(badString));

        // 4) JSON 数组：不调用商品服务，不泄漏 LinkedHashMap / 反序列化类型信息
        Scenario arrayArgs = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "[]")),
                ConversationPolicy.defaults(), true);
        verify(arrayArgs.feign, times(0)).getProductDetail(anyLong());
        assertTrue(arrayArgs.toolResults(0).contains("[工具参数无效]"), arrayArgs.toolResults(0));
        assertTrue(joinedModelInputs(arrayArgs).contains("[工具参数无效]"), joinedModelInputs(arrayArgs));
        assertFalse(joinedModelInputs(arrayArgs).contains("[工具执行失败]"), joinedModelInputs(arrayArgs));
        assertFalse(joinedModelInputs(arrayArgs).contains("LinkedHashMap"), joinedModelInputs(arrayArgs));
        assertFalse(joinedModelInputs(arrayArgs).contains("Cannot deserialize"), joinedModelInputs(arrayArgs));
        assertFalse(arrayArgs.toolResults(0).contains("Cannot deserialize"), arrayArgs.toolResults(0));
        assertTrue(modelToolCallArguments(arrayArgs).stream().allMatch("{}"::equals),
                "非法无参工具调用进入模型历史应被清理为 {}: " + modelToolCallArguments(arrayArgs));
    }

    @Test
    @DisplayName("商品工具耗时超过提供商超时：外层流超时叠加工具等待预算，不被提前中断且正常完成")
    void toolExecutionLongerThanProviderTimeoutIsNotCutByOuterStreamTimeout() {
        Scenario scenario = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")),
                ConversationPolicy.defaults(), true, 1000, 3000, 4, 1200);

        verify(scenario.feign, times(1)).getProductDetail(PRODUCT_ID);
        assertEquals("最终回答", scenario.result.answer());
        assertEquals(1, scenario.result.toolCalls().size());
        assertEquals(com.youyu.ai.domain.model.AiToolCall.STATUS_SUCCESS,
                scenario.result.toolCalls().get(0).getStatus());
        assertTrue(scenario.toolResults(0).contains("商品名称"), scenario.toolResults(0));
    }

    @Test
    @DisplayName("工具卡住超过外层超时：未完成工具按超时收尾并补发一次 tool_result，迟到回调被忽略且记录保留")
    void outerTimeoutFinalizesUnfinishedToolCallAndIgnoresLateResult() throws Exception {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("丹东草莓");
        product.setDescription("产地直发");
        product.setStatus(1);
        product.setStock(10L);
        when(feign.getProductDetail(PRODUCT_ID)).thenAnswer(invocation -> {
            Thread.sleep(2200);
            return Result.success(product);
        });
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")));
        // 外层流超时预算 = 1000 + 1 * 100 = 1100ms，工具 2200ms 后才返回
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 1000, 100, 1);
        List<ChatStreamEvent> events = new ArrayList<>();
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ChatRunRequest request = new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, ConversationPolicy.defaults());

        com.youyu.ai.domain.model.AiStreamAbortedException error = org.junit.jupiter.api.Assertions.assertThrows(
                com.youyu.ai.domain.model.AiStreamAbortedException.class,
                () -> adapter.stream(request, events::add));

        assertEquals(1, error.getToolCalls().size(), "已开始的工具调用不能丢记录");
        assertEquals(com.youyu.ai.domain.model.AiToolCall.STATUS_TIMEOUT, error.getToolCalls().get(0).getStatus());
        assertTrue(error.getToolCalls().get(0).getResult().contains("[工具执行超时]"),
                error.getToolCalls().get(0).getResult());
        List<ChatStreamEvent> results = events.stream()
                .filter(event -> ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type()))
                .toList();
        assertEquals(1, results.size(), "超时收尾应只补发一次 tool_result: " + events);
        assertTrue(String.valueOf(results.get(0)).contains("工具执行超时"), String.valueOf(results.get(0)));

        // 等迟到的真实工具结果返回：不能再产生第二条 tool_result
        Thread.sleep(1400);
        List<ChatStreamEvent> afterLateResult = events.stream()
                .filter(event -> ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type()))
                .toList();
        assertEquals(1, afterLateResult.size(), "迟到工具完成不应重复下发 tool_result: " + events);
    }

    @Test
    @DisplayName("框架异常处理器：工具异常转换后的文本只返回固定占位并标记失败，不携带异常详情")
    void frameworkExceptionProcessorOnlyReturnsFixedPlaceholder() {
        ProductFactsTool.clearFailureHint();
        org.springframework.ai.tool.execution.ToolExecutionException error =
                new org.springframework.ai.tool.execution.ToolExecutionException(
                        mock(org.springframework.ai.tool.definition.ToolDefinition.class),
                        new IllegalStateException("db-password-secret"));

        String processed = ToolCallInterceptor.SAFE_EXCEPTION_PROCESSOR.process(error);

        assertEquals("[工具执行失败]", processed);
        assertEquals(ProductFactsTool.FAILURE_ERROR, ProductFactsTool.consumeFailureHint());
        assertFalse(processed.contains("db-password-secret"));
        assertFalse(processed.contains("IllegalStateException"));
    }

    @Test
    @DisplayName("真实工具循环 + 摘要开启：首轮连续两次工具调用触发阈值时跳过摘要，当前轮完整工具链保留")
    void summarizationDoesNotCutCurrentTurnToolChain() {
        ConversationPolicy summaryPolicy = new ConversationPolicy(10, 10, true, 1, 2, 2);
        Scenario scenario = runScenario(List.of(
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}")), summaryPolicy, true);

        verify(scenario.feign, times(2)).getProductDetail(PRODUCT_ID);
        assertEquals("最终回答", scenario.result.answer());
        List<Message> finalPrompt = scenario.model.prompts.get(scenario.model.prompts.size() - 1).getInstructions();
        List<ToolResponseMessage.ToolResponse> responses = finalPrompt.stream()
                .filter(ToolResponseMessage.class::isInstance)
                .map(ToolResponseMessage.class::cast)
                .flatMap(message -> message.getResponses().stream())
                .toList();
        assertEquals(2, responses.size(), "两次工具调用的响应都应保留，不能被摘要裁掉");
        assertTrue(finalPrompt.stream().noneMatch(m -> m.getText() != null
                && m.getText().startsWith(ConversationSummaryHook.SUMMARY_PREFIX)), "首轮没有可安全压缩的历史，应跳过摘要");
    }

    @Test
    @DisplayName("检查点写入边界脱敏：非法工具入参在每次检查点写入时均为 {}，保留 1 / 10 个检查点均无残留")
    void checkpointWritesAreSanitizedForDefaultAndLargeRetention() {
        for (int retained : List.of(1, 10)) {
            RecordingCheckpointSaver saver = new RecordingCheckpointSaver();
            Scenario scenario = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "bad-string")),
                    ConversationPolicy.defaults(), true, 30_000, 3000, 4, 0, retained, saver);

            verify(scenario.feign, times(0)).getProductDetail(anyLong());
            assertTrue(saver.writtenArguments.size() >= 3,
                    "retained=" + retained + " 模型 / 工具节点应产生多次检查点写入: " + saver.writtenArguments);
            assertTrue(saver.writtenArguments.stream().flatMap(List::stream).allMatch("{}"::equals),
                    "retained=" + retained + " 每次检查点写入都不能包含非法参数: " + saver.writtenArguments);
            List<Checkpoint> remaining = new ArrayList<>(saver.list(RunnableConfig.builder()
                    .threadId("ai-chat/" + USER + "/" + CONVERSATION_ID)
                    .build()));
            assertFalse(remaining.isEmpty(), "retained=" + retained + " 应保留检查点");
            for (Checkpoint checkpoint : remaining) {
                Object stateMessages = checkpoint.getState() == null ? null : checkpoint.getState().get("messages");
                if (stateMessages instanceof List<?> messages) {
                    for (Object item : messages) {
                        if (item instanceof AssistantMessage assistant) {
                            assistant.getToolCalls().forEach(call -> assertEquals("{}", call.arguments(),
                                    "retained=" + retained + " 残留检查点仍包含非法参数"));
                        }
                    }
                }
            }
        }
    }

    @Test
    @DisplayName("客户端在 tool_call 事件发送时取消：不执行工具、不记超时，模型已产生的 token 用量仍保留")
    void clientCancelDuringToolCallEventKeepsUsageWithoutTimeout() {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("丹东草莓");
        product.setStatus(1);
        product.setStock(10L);
        when(feign.getProductDetail(PRODUCT_ID)).thenReturn(Result.success(product));
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")));
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 30_000, 3000, 4, 1, new MemorySaver());
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ChatRunRequest request = new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, ConversationPolicy.defaults());
        List<ChatStreamEvent> events = new ArrayList<>();

        AiStreamFailedException error = assertThrows(AiStreamFailedException.class, () -> adapter.stream(request, event -> {
            if (ChatStreamEvent.TYPE_TOOL_CALL.equals(event.type())) {
                throw new AiStreamCancelledException();
            }
            events.add(event);
        }));

        assertTrue(error.getCauseException() instanceof AiStreamCancelledException, "原始取消原因需保留: " + error.getCauseException());
        assertEquals(1, error.getModelCalls().size(), "模型调用已返回 usage，必须带出结算事实");
        assertEquals(10, error.getModelCalls().get(0).promptTokens());
        assertEquals(2, error.getModelCalls().get(0).completionTokens());
        verify(feign, times(0)).getProductDetail(anyLong());
        assertTrue(events.stream().noneMatch(event -> ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type())),
                "工具未执行，不应补发 tool_result 或误记超时: " + events);
    }

    @Test
    @DisplayName("工具上限 -1 表示不限次数：单工具 -1 / 总次数 4 时商品工具可用到总上限再移除定义")
    void negativeToolLimitMeansUnlimitedNotZero() {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("丹东草莓");
        product.setStatus(1);
        product.setStock(10L);
        when(feign.getProductDetail(PRODUCT_ID)).thenReturn(Result.success(product));
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(java.util.Collections.nCopies(6,
                new Step(ProductFactsTool.TOOL_NAME, "{}")));
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 30_000, 3000, 4);
        ReflectionTestUtils.setField(adapter, "maxCallsPerTool", -1);
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ChatRunRequest request = new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, ConversationPolicy.defaults());

        ChatRunResult result = adapter.stream(request, event -> { });

        verify(feign, times(4)).getProductDetail(PRODUCT_ID);
        assertEquals(4, result.toolCalls().size());
        assertEquals("最终回答", result.answer());
        assertEquals(List.of(true, true, true, true, false), model.toolsOffered,
                "-1 不限单工具次数时按总次数 4 控制，达到总上限后移除工具定义");
    }

    @Test
    @DisplayName("未注册工具产生的工具响应计入总次数预算：占满总额度后立即停止提供商品工具")
    void unregisteredToolResponsesCountTowardTotalToolBudget() {
        List<Step> steps = List.of(
                new Step("unknownTool", "{}"),
                new Step("unknownTool", "{}"),
                new Step("unknownTool", "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"));
        Scenario scenario = runScenario(steps, ConversationPolicy.defaults(), true);

        verify(scenario.feign, times(1)).getProductDetail(PRODUCT_ID);
        assertEquals("最终回答", scenario.result.answer());
        assertEquals(1, scenario.result.toolCalls().stream()
                        .filter(call -> ProductFactsTool.TOOL_NAME.equals(call.getToolName())).count(),
                "只有 1 次商品工具真正执行");
        assertEquals(List.of(true, true, true, true, false), scenario.model.toolsOffered,
                "未注册工具响应占满总次数预算后应立即移除商品工具定义");
        assertEquals(5, scenario.model.prompts.size(), "不应出现框架反复拒绝商品调用的额外模型调用");
    }

    @Test
    @DisplayName("商品工具达到调用上限后立即移除工具定义，模型不再发起被框架拒绝的无效调用")
    void toolDefinitionRemovedOnceToolCallBudgetExhausted() {
        List<Step> steps = List.of(
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}"));
        Scenario scenario = runScenario(steps, ConversationPolicy.defaults(), true);

        verify(scenario.feign, times(2)).getProductDetail(PRODUCT_ID);
        assertEquals("最终回答", scenario.result.answer());
        assertEquals(2, scenario.result.toolCalls().size());
        assertEquals(List.of(true, true, false), scenario.model.toolsOffered,
                "两次工具调用后应立即去掉工具定义，由模型直接生成最终回答");
        assertEquals(3, scenario.model.prompts.size());
    }

    @Test
    @DisplayName("没有 productId 的轮次不提供商品工具定义，模型直接生成回答")
    void noProductContextDoesNotOfferProductTool() {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")));
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 30_000, 3000, 4);
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ChatRunRequest request = new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "随便聊聊",
                null, SYSTEM_PROMPT, target, ConversationPolicy.defaults());

        ChatRunResult result = adapter.stream(request, event -> { });

        verify(feign, times(0)).getProductDetail(anyLong());
        assertEquals("最终回答", result.answer());
        assertEquals(List.of(false), model.toolsOffered, "没有商品上下文的轮次不应向模型提供商品工具");
    }

    @Test
    @DisplayName("模型调用上限 1：不注册商品工具，模型直接生成回答，不进入工具循环")
    void modelCallLimitOneDisablesProductTool() {
        ConversationPolicy policy = new ConversationPolicy(10, 1, false, 800, 4, 2);
        Scenario scenario = runScenario(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")), policy, true);

        verify(scenario.feign, times(0)).getProductDetail(anyLong());
        assertEquals("最终回答", scenario.result.answer());
        assertTrue(scenario.result.toolCalls().isEmpty());
        assertEquals(List.of(false), scenario.model.toolsOffered, "上限 1 时不应向模型提供商品工具定义");
        assertEquals(1, scenario.model.prompts.size());
    }

    @Test
    @DisplayName("模型调用上限 2：首次调用提供工具，最后一次调用去掉工具定义并生成回答")
    void modelCallLimitTwoAllowsOneToolThenFinalAnswer() {
        ConversationPolicy policy = new ConversationPolicy(10, 2, false, 800, 4, 2);
        Scenario scenario = runScenario(List.of(
                new Step(ProductFactsTool.TOOL_NAME, "{}"),
                new Step(ProductFactsTool.TOOL_NAME, "{}")), policy, true);

        verify(scenario.feign, times(1)).getProductDetail(PRODUCT_ID);
        assertEquals("最终回答", scenario.result.answer());
        assertEquals(1, scenario.result.toolCalls().size());
        assertTrue(scenario.toolResults(0).contains("商品名称"), scenario.toolResults(0));
        assertEquals(List.of(true, false), scenario.model.toolsOffered,
                "第一次模型调用保留工具，最后一次允许调用应清空工具定义让模型直接回答");
        assertEquals(2, scenario.model.prompts.size());
    }

    @Test
    @DisplayName("跨轮商品工具历史过滤：已完成轮次的商品工具调用与结果不进入下一轮模型请求，当前轮工具链保留")
    void completedTurnProductToolResultsAreNotSentToLaterTurns() {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("Prod888");
        product.setDescription("");
        product.setStatus(1);
        product.setStock(5L);
        when(feign.getProductDetail(PRODUCT_ID)).thenReturn(Result.success(product));
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")));
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 30_000, 3000, 4, 1, new MemorySaver());
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ConversationPolicy policy = new ConversationPolicy(10, 10, false, 800, 4, 2);

        adapter.stream(new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, policy), event -> { });
        adapter.stream(new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID + 1, "那这个呢",
                777L, SYSTEM_PROMPT, target, policy), event -> { });
        adapter.stream(new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID + 2, "随便聊聊",
                null, SYSTEM_PROMPT, target, policy), event -> { });

        verify(feign, times(1)).getProductDetail(PRODUCT_ID);
        verify(feign, times(0)).getProductDetail(777L);
        // 第一轮最终回答请求保留当前轮完整工具链
        List<Message> firstTurnFinal = model.prompts.get(1).getInstructions();
        assertTrue(firstTurnFinal.stream().anyMatch(ToolResponseMessage.class::isInstance),
                "当前轮工具结果应进入本轮模型请求");
        // 第二 / 第三轮请求不再携带已完成轮次的商品工具响应，但正常用户问答历史保留
        for (int promptIndex : List.of(2, 3)) {
            List<Message> instructions = model.prompts.get(promptIndex).getInstructions();
            assertTrue(instructions.stream().noneMatch(m -> m instanceof ToolResponseMessage response
                            && response.getResponses().stream().anyMatch(r -> "getProductFacts".equals(r.name()))),
                    "旧商品工具响应不应进入后续轮次请求: " + instructions);
            assertTrue(instructions.stream().noneMatch(m -> m instanceof AssistantMessage assistant
                            && assistant.hasToolCalls()
                            && assistant.getToolCalls().stream().anyMatch(call -> "getProductFacts".equals(call.name()))),
                    "旧商品工具调用不应进入后续轮次请求: " + instructions);
            assertTrue(instructions.stream().noneMatch(m -> m.getText() != null && m.getText().contains("Prod888")),
                    "旧商品事实不应进入后续轮次请求: " + instructions);
            assertTrue(instructions.stream().anyMatch(m -> "这个商品怎么样".equals(m.getText())),
                    "正常历史用户消息应保留: " + instructions);
        }
    }

    private Scenario runScenario(List<Step> steps, ConversationPolicy policy, boolean provideProduct) {
        return runScenario(steps, policy, provideProduct, 30_000, 3000, 4, 0);
    }

    private Scenario runScenario(List<Step> steps, ConversationPolicy policy, boolean provideProduct,
                                 int timeoutMs, long toolWaitAllowanceMs, int maxTotalToolCalls, long rpcDelayMs) {
        return runScenario(steps, policy, provideProduct, timeoutMs, toolWaitAllowanceMs, maxTotalToolCalls,
                rpcDelayMs, 1, new MemorySaver());
    }

    private Scenario runScenario(List<Step> steps, ConversationPolicy policy, boolean provideProduct,
                                 int timeoutMs, long toolWaitAllowanceMs, int maxTotalToolCalls, long rpcDelayMs,
                                 int checkpointsRetained, BaseCheckpointSaver checkpointSaver) {
        ProductFeignClient feign = mock(ProductFeignClient.class);
        if (provideProduct) {
            ProductDetailDTO product = new ProductDetailDTO();
            product.setProductName("丹东草莓");
            product.setDescription("产地直发");
            product.setStatus(1);
            product.setStock(10L);
            when(feign.getProductDetail(PRODUCT_ID)).thenAnswer(invocation -> {
                if (rpcDelayMs > 0) {
                    Thread.sleep(rpcDelayMs);
                }
                return Result.success(product);
            });
        }
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(steps);
        ReactAgentConversationAdapter adapter = adapter(model, productTool, timeoutMs, toolWaitAllowanceMs,
                maxTotalToolCalls, checkpointsRetained, checkpointSaver);
        List<ChatStreamEvent> events = new ArrayList<>();
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ChatRunRequest request = new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, policy);
        ChatRunResult result = adapter.stream(request, events::add);
        return new Scenario(feign, model, events, result);
    }

    private ProductFactsTool productTool(ProductFeignClient feign) {
        ProductFactsTool productTool = new ProductFactsTool();
        ReflectionTestUtils.setField(productTool, "productFeignClient", feign);
        ReflectionTestUtils.setField(productTool, "enabled", true);
        return productTool;
    }

    private ReactAgentConversationAdapter adapter(ChatModel model, ProductFactsTool productTool) {
        return adapter(model, productTool, 30_000, 3000, 4);
    }

    private ReactAgentConversationAdapter adapter(ChatModel model, ProductFactsTool productTool,
                                                  int timeoutMs, long toolWaitAllowanceMs, int maxTotalToolCalls) {
        return adapter(model, productTool, timeoutMs, toolWaitAllowanceMs, maxTotalToolCalls, 1, new MemorySaver());
    }

    private ReactAgentConversationAdapter adapter(ChatModel model, ProductFactsTool productTool,
                                                  int timeoutMs, long toolWaitAllowanceMs, int maxTotalToolCalls,
                                                  int checkpointsRetained, BaseCheckpointSaver checkpointSaver) {
        AiProviderConfig config = AiProviderConfig.create("mock", "Mock", "https://example.com/v1",
                "sk-1234567890", true, timeoutMs, 2, "CUSTOM", 0, "{}");
        config.setId(1L);
        ProviderCatalog providers = mock(ProviderCatalog.class);
        when(providers.require("mock")).thenReturn(config);
        AiChatClientRegistry registry = mock(AiChatClientRegistry.class);
        when(registry.clientOf(any())).thenReturn(ChatClient.create(model));
        when(registry.chatModelOf(any())).thenReturn(model);
        ModelCatalog models = mock(ModelCatalog.class);
        when(models.findEnabledChat(anyLong())).thenReturn(Optional.empty());

        AiTurnRecorderRegistry recorderRegistry = new AiTurnRecorderRegistry();
        ModelCallStreamingInterceptor streamingInterceptor = new ModelCallStreamingInterceptor();
        ReflectionTestUtils.setField(streamingInterceptor, "recorderRegistry", recorderRegistry);
        ToolCallInterceptor toolCallInterceptor = new ToolCallInterceptor();
        ReflectionTestUtils.setField(toolCallInterceptor, "recorderRegistry", recorderRegistry);

        ReactAgentConversationAdapter adapter = new ReactAgentConversationAdapter();
        ReflectionTestUtils.setField(adapter, "providerCatalog", providers);
        ReflectionTestUtils.setField(adapter, "modelCatalog", models);
        ReflectionTestUtils.setField(adapter, "chatClientRegistry", registry);
        ReflectionTestUtils.setField(adapter, "checkpointSaver", checkpointSaver);
        ReflectionTestUtils.setField(adapter, "recorderRegistry", recorderRegistry);
        ReflectionTestUtils.setField(adapter, "modelCallStreamingInterceptor", streamingInterceptor);
        ReflectionTestUtils.setField(adapter, "toolCallInterceptor", toolCallInterceptor);
        ReflectionTestUtils.setField(adapter, "productFactsTool", productTool);
        ReflectionTestUtils.setField(adapter, "productFactsEnabled", true);
        ReflectionTestUtils.setField(adapter, "maxTotalToolCalls", maxTotalToolCalls);
        ReflectionTestUtils.setField(adapter, "toolWaitAllowanceMs", toolWaitAllowanceMs);
        ReflectionTestUtils.setField(adapter, "checkpointsRetained", checkpointsRetained);
        ReflectionTestUtils.setField(adapter, "sseResultMaxChars", 2048);
        return adapter;
    }

    /** 所有模型请求里历史 AssistantMessage 携带的工具入参 */
    private static List<String> modelToolCallArguments(Scenario scenario) {
        List<String> arguments = new ArrayList<>();
        for (Prompt prompt : scenario.model.prompts) {
            for (Message message : prompt.getInstructions()) {
                if (message instanceof AssistantMessage assistant && assistant.hasToolCalls()) {
                    assistant.getToolCalls().forEach(call -> arguments.add(call.arguments()));
                }
            }
        }
        return arguments;
    }

    private static String joinedModelInputs(Scenario scenario) {
        StringBuilder inputs = new StringBuilder();
        for (Prompt prompt : scenario.model.prompts) {
            for (Message message : prompt.getInstructions()) {
                if (message.getText() != null) {
                    inputs.append(message.getText()).append('\n');
                }
                if (message instanceof ToolResponseMessage toolResponse) {
                    toolResponse.getResponses().forEach(r -> inputs.append(r.responseData()).append('\n'));
                }
            }
        }
        return inputs.toString();
    }

    private record Step(String toolName, String arguments) {
    }

    private record Scenario(ProductFeignClient feign, ScriptedToolModel model,
                            List<ChatStreamEvent> events, ChatRunResult result) {

        String toolResults(int index) {
            List<ChatStreamEvent> results = events.stream()
                    .filter(event -> ChatStreamEvent.TYPE_TOOL_RESULT.equals(event.type()))
                    .toList();
            assertTrue(results.size() > index, "缺少 tool_result 事件: " + events);
            return String.valueOf(results.get(index));
        }
    }

    /** 记录每次 put 时待持久化状态里的工具入参，同时委托 MemorySaver 保留检查点 */
    private static final class RecordingCheckpointSaver implements BaseCheckpointSaver {

        private final BaseCheckpointSaver delegate = new MemorySaver();
        private final List<List<String>> writtenArguments = new ArrayList<>();

        @Override
        public Collection<Checkpoint> list(RunnableConfig config) {
            return delegate.list(config);
        }

        @Override
        public Optional<Checkpoint> get(RunnableConfig config) {
            return delegate.get(config);
        }

        @Override
        public RunnableConfig put(RunnableConfig config, Checkpoint checkpoint) throws Exception {
            List<String> arguments = new ArrayList<>();
            if (checkpoint.getState() != null
                    && checkpoint.getState().get("messages") instanceof List<?> messages) {
                for (Object item : messages) {
                    if (item instanceof AssistantMessage assistant) {
                        assistant.getToolCalls().forEach(call -> arguments.add(call.arguments()));
                    }
                }
            }
            writtenArguments.add(arguments);
            return delegate.put(config, checkpoint);
        }

        @Override
        public Tag release(RunnableConfig config) throws Exception {
            return delegate.release(config);
        }
    }

    @Test
    @DisplayName("检查点真实序列化往返：SpringAIStateSerializer 编解码后结构完整、无参数泄漏、跨轮可继续对话")
    void checkpointsSurviveRealStateSerializerRoundTrip() {
        SerializingRoundTripSaver inner = new SerializingRoundTripSaver();
        BaseCheckpointSaver saver = new SanitizingCheckpointSaver(inner);
        ProductFeignClient feign = mock(ProductFeignClient.class);
        ProductDetailDTO product = new ProductDetailDTO();
        product.setProductName("丹东草莓");
        product.setStatus(1);
        product.setStock(10L);
        when(feign.getProductDetail(PRODUCT_ID)).thenReturn(Result.success(product));
        ProductFactsTool productTool = productTool(feign);
        ScriptedToolModel model = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "{}")));
        ReactAgentConversationAdapter adapter = adapter(model, productTool, 30_000, 3000, 4, 10, saver);
        ChatTarget target = new ChatTarget(1L, "mock", "base-model", null, null, 150, 600);
        ConversationPolicy policy = ConversationPolicy.defaults();

        // 第一轮故意给非法参数：模型在检查点里留下的调用参数应被清理为 {} 且经真实序列化往返
        ScriptedToolModel invalidModel = new ScriptedToolModel(List.of(new Step(ProductFactsTool.TOOL_NAME, "bad-string")));
        ReactAgentConversationAdapter invalidAdapter = adapter(invalidModel, productTool, 30_000, 3000, 4, 10, saver);
        invalidAdapter.stream(new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID, "这个商品怎么样",
                PRODUCT_ID, SYSTEM_PROMPT, target, policy), event -> { });

        assertFalse(inner.serializedCount == 0, "应有检查点经过真实序列化往返");
        for (Checkpoint checkpoint : inner.memory.list(RunnableConfig.builder()
                .threadId("ai-chat/" + USER + "/" + CONVERSATION_ID).build())) {
            assertNoStateLeak(checkpoint.getState());
            Object messages = checkpoint.getState().get("messages");
            if (messages instanceof List<?> list) {
                for (Object item : list) {
                    assertTrue(item instanceof Message, "序列化往返后 messages 元素仍应为 Message，实际: " + item.getClass());
                }
            }
        }

        // 第二轮在同一 conversation 上继续提问并正常调用工具：验证读回反序列化后的检查点能恢复上下文
        ChatRunResult second = adapter.stream(new ChatRunRequest(USER, CONVERSATION_ID, TURN_ID + 1, "再查一次",
                PRODUCT_ID, SYSTEM_PROMPT, target, policy), event -> { });
        assertEquals("最终回答", second.answer());
        verify(feign, times(1)).getProductDetail(PRODUCT_ID);
    }

    private static void assertNoStateLeak(Object value) {
        assertFalse(value instanceof RequestContextInterceptor.ModelCallBudget,
                "ModelCallBudget 不应进入持久化图状态");
        if (value instanceof String text) {
            assertFalse(text.contains("bad-string"), "持久化状态序列化后仍残留非法参数 bad-string");
        } else if (value instanceof Map<?, ?> map) {
            map.values().forEach(ToolLoopRegressionTest::assertNoStateLeak);
        } else if (value instanceof Collection<?> collection) {
            collection.forEach(ToolLoopRegressionTest::assertNoStateLeak);
        } else if (value instanceof AssistantMessage assistant) {
            assistant.getToolCalls().forEach(call -> assertNoStateLeak(call.arguments()));
        } else if (value instanceof Message message) {
            assertNoStateLeak(message.getText());
        }
    }

    /** 模拟 PostgresSaver：put 时经 SpringAIStateSerializer 序列化+反序列化后再落存储 */
    private static final class SerializingRoundTripSaver implements BaseCheckpointSaver {

        private final SpringAIStateSerializer serializer = new SpringAIStateSerializer();
        private final MemorySaver memory = new MemorySaver();
        private int serializedCount;

        @Override
        public Collection<Checkpoint> list(RunnableConfig config) {
            return memory.list(config);
        }

        @Override
        public Optional<Checkpoint> get(RunnableConfig config) {
            return memory.get(config);
        }

        @Override
        public RunnableConfig put(RunnableConfig config, Checkpoint checkpoint) throws Exception {
            byte[] bytes = serializer.dataToBytes(checkpoint.getState());
            Map<String, Object> restored = serializer.dataFromBytes(bytes);
            serializedCount++;
            return memory.put(config, Checkpoint.builder()
                    .id(checkpoint.getId())
                    .nodeId(checkpoint.getNodeId())
                    .nextNodeId(checkpoint.getNextNodeId())
                    .state(restored)
                    .build());
        }

        @Override
        public Tag release(RunnableConfig config) throws Exception {
            return memory.release(config);
        }
    }

    /** 测试专用脚本模型：按步骤返回工具调用，最后一步返回正文；只在请求确实提供该工具时返回工具调用 */
    static final class ScriptedToolModel implements ChatModel {

        private final List<Step> steps;
        private final List<Prompt> prompts = new ArrayList<>();
        private final List<Boolean> toolsOffered = new ArrayList<>();
        private int index;

        ScriptedToolModel(List<Step> steps) {
            this.steps = steps;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            return next(prompt);
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.just(next(prompt));
        }

        @Override
        public org.springframework.ai.chat.prompt.ChatOptions getOptions() {
            // 与生产 OpenAiChatModel.getOptions() 一致：基础选项实现 ToolCallingChatOptions，
            // 否则 ChatClient 合入请求选项时会丢掉工具回调，测试就看不到工具定义是否被移除
            return ToolCallingChatOptions.builder().build();
        }

        private ChatResponse next(Prompt prompt) {
            prompts.add(prompt);
            boolean productToolOffered = productToolOffered(prompt);
            toolsOffered.add(productToolOffered);
            ChatResponseMetadata metadata = ChatResponseMetadata.builder()
                    .usage(new DefaultUsage(10, 2))
                    .build();
            if (productToolOffered && index < steps.size()) {
                int current = index++;
                Step step = steps.get(current);
                AssistantMessage message = AssistantMessage.builder()
                        .content("")
                        .toolCalls(List.of(new AssistantMessage.ToolCall("call-" + (current + 1),
                                "function", step.toolName(), step.arguments())))
                        .build();
                return new ChatResponse(List.of(new Generation(message)), metadata);
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage("最终回答"))), metadata);
        }

        private static boolean productToolOffered(Prompt prompt) {
            if (prompt.getOptions() instanceof ToolCallingChatOptions options
                    && options.getToolCallbacks() != null) {
                return options.getToolCallbacks().stream().anyMatch(callback ->
                        callback.getToolDefinition() != null
                                && ProductFactsTool.TOOL_NAME.equals(callback.getToolDefinition().name()));
            }
            return false;
        }
    }
}
