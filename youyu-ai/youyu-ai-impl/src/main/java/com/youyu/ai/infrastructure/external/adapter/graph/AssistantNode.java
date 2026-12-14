package com.youyu.ai.infrastructure.external.adapter.graph;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.action.AsyncNodeAction;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * 会话图里唯一的知识节点：一次「拼 prompt → 拉流 → 推 delta → 回填 state」。
 * <p>
 * 上下文不再是拼成一大段字符串的 system prompt，而是 state 里的 {@code history}
 * （{@link Message} 列表）+ 本轮 {@code input}：这就是将来挂工具、挂检索片段的位置，
 * 它们都只是多几条 message，不需要改节点外的任何代码。
 * <p>
 * 降级重试留在节点内部，而不是图外面：图的 checkpoint 记的是"跑到哪一步"，
 * 一次模型调用内部换 provider 不算新的执行步骤，重跑节点才会把同一提问注入两次。
 * 代价是吐过字之后不能再换——那会让用户看到两段回答，所以吐字后的失败以
 * {@link AiStreamAbortedException} 带现场上抛，由应用层结算 PARTIAL，不再重试。
 * <p>
 * 节点不回写 history：跨轮上下文的唯一来源是 {@code yy_ai_message}，
 * 下一轮由应用层从库里重读；往 state 回写一份没人消费的窗口只会撑大 checkpoint。
 */
@Slf4j
@Component
public class AssistantNode implements AsyncNodeAction {

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    @Resource
    private StreamSinkRegistry streamSinkRegistry;

    @Override
    public CompletableFuture<Map<String, Object>> apply(OverAllState state) {
        try {
            return CompletableFuture.completedFuture(run(state));
        } catch (RuntimeException e) {
            // 交给图的错误通道：上层 invoke 能原样收到这个异常
            CompletableFuture<Map<String, Object>> failed = new CompletableFuture<>();
            failed.completeExceptionally(e);
            return failed;
        }
    }

    private Map<String, Object> run(OverAllState state) {
        RunContext ctx = RunContext.of(state, streamSinkRegistry);
        AiProviderConfig primary = providerCatalog.require(ctx.primaryProviderCode());

        try {
            return call(primary, ctx, new Attempt());
        } catch (AiStreamAbortedException e) {
            // 吐过字就不能重试：用户已经看到半截，再来一次会出现两段回答
            throw e;
        } catch (RuntimeException primaryFailure) {
            if (!StringUtils.hasText(ctx.fallbackProviderCode())
                    || ctx.fallbackProviderCode().equals(ctx.primaryProviderCode())) {
                throw primaryFailure;
            }
            AiProviderConfig fallback;
            try {
                fallback = providerCatalog.require(ctx.fallbackProviderCode());
            } catch (RuntimeException e) {
                log.warn("降级提供商不可用: {}", ctx.fallbackProviderCode());
                throw primaryFailure;
            }
            log.warn("AI 助理主提供商失败，首 token 前切降级: primary={} fallback={}",
                    ctx.primaryProviderCode(), ctx.fallbackProviderCode());
            return call(fallback, ctx, new Attempt());
        }
    }

    /**
     * 真正的一次模型调用。上下文按「system → history → 本轮提问」排好，
     * 顺序交给模型；OpenAI 兼容协议要求 system 在最前，这条顺序由这里保证。
     */
    private Map<String, Object> call(AiProviderConfig config, RunContext ctx, Attempt attempt) {
        List<Message> messages = new ArrayList<>(ctx.history().size() + 2);
        if (StringUtils.hasText(ctx.system())) {
            messages.add(new SystemMessage(ctx.system()));
        }
        messages.addAll(ctx.history());
        messages.add(new UserMessage(ctx.input()));

        ChatOptions.Builder<?> options = ChatOptions.builder()
                .model(StringUtils.hasText(ctx.model()) ? ctx.model() : config.getModel());
        if (ctx.temperature() != null) {
            options.temperature(ctx.temperature());
        }
        if (ctx.maxTokens() != null) {
            options.maxTokens(ctx.maxTokens());
        }

        try {
            chatClientRegistry.clientOf(config).prompt()
                    .messages(messages)
                    .options(options)
                    .stream()
                    .chatResponse()
                    // 没有它，厂商 hang 住时虚拟线程会一直等，账本也永远停在 RUNNING
                    .timeout(Duration.ofMillis(config.getTimeoutMs()))
                    .doOnNext(response -> {
                        String chunk = textOf(response);
                        if (!chunk.isEmpty()) {
                            attempt.firstToken = true;
                            attempt.answer.append(chunk);
                            ctx.sink().accept(ChatStreamEvent.delta(chunk));
                        }
                        accumulate(response, attempt);
                    })
                    .blockLast();
        } catch (RuntimeException e) {
            if (attempt.firstToken) {
                // 吐字后的失败带结算现场上抛：账本的 PARTIAL 要用真实用量与真实提供商
                throw new AiStreamAbortedException(attempt.answer.toString(), config.getProviderCode(),
                        attempt.promptTokens, attempt.completionTokens, e);
            }
            throw e;
        }

        Map<String, Object> output = new HashMap<>();
        output.put(GraphKeys.ANSWER, attempt.answer.toString());
        output.put(GraphKeys.PROMPT_TOKENS, attempt.promptTokens);
        output.put(GraphKeys.COMPLETION_TOKENS, attempt.completionTokens);
        output.put(GraphKeys.USED_PROVIDER, config.getProviderCode());
        output.put(GraphKeys.MODEL, StringUtils.hasText(ctx.model()) ? ctx.model() : config.getModel());
        return output;
    }

    private static String textOf(ChatResponse response) {
        if (response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
    }

    /**
     * 累加 usage。流式末块通常带 usage；个别厂商不回就按片段数粗略补 1，
     * 不按字符估算 token（估出来的数对账对不上）。
     */
    private static void accumulate(ChatResponse response, Attempt attempt) {
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        if (usage != null && usage.getPromptTokens() != null && usage.getPromptTokens() > 0) {
            attempt.promptTokens = usage.getPromptTokens();
        }
        if (usage != null && usage.getCompletionTokens() != null && usage.getCompletionTokens() > 0) {
            attempt.completionTokens = usage.getCompletionTokens();
        } else if (!textOf(response).isEmpty()) {
            attempt.completionTokens += 1;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Message> historyOf(OverAllState state) {
        return state.value(GraphKeys.HISTORY)
                .filter(List.class::isInstance)
                .map(v -> (List<Message>) v)
                .orElseGet(List::of);
    }

    private static String stringOf(OverAllState state, String key) {
        return state.value(key).map(Object::toString).orElse("");
    }

    /**
     * 一次运行的全部输入，从 state 解析一次、整场传递。
     * 目的只有两个：{@code call} 不用背 7 个参数；state 的读取错误在入口处暴露一次。
     */
    private record RunContext(String requestId, String system, List<Message> history, String input,
                              String model, String primaryProviderCode, String fallbackProviderCode,
                              Double temperature, Integer maxTokens, Consumer<ChatStreamEvent> sink) {

        static RunContext of(OverAllState state, StreamSinkRegistry sinks) {
            return new RunContext(
                    stringOf(state, GraphKeys.REQUEST_ID),
                    stringOf(state, GraphKeys.SYSTEM),
                    historyOf(state),
                    stringOf(state, GraphKeys.INPUT),
                    stringOf(state, GraphKeys.MODEL),
                    stringOf(state, GraphKeys.PRIMARY_PROVIDER),
                    stringOf(state, GraphKeys.FALLBACK_PROVIDER),
                    state.value(GraphKeys.TEMPERATURE).map(Double.class::cast).orElse(null),
                    state.value(GraphKeys.MAX_TOKENS).map(Integer.class::cast).orElse(null),
                    sinks.require(stringOf(state, GraphKeys.REQUEST_ID)));
        }
    }

    /** 一次调用（含降级前的首次尝试）的中间态 */
    private static final class Attempt {
        private final StringBuilder answer = new StringBuilder();
        private boolean firstToken;
        private int promptTokens;
        private int completionTokens;
    }
}