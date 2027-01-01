package com.youyu.ai.interfaces.controller;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.service.AiChatApplicationService;
import com.youyu.ai.domain.model.AiToolCall;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.TurnContextSnapshot;
import com.youyu.ai.interfaces.vo.BootstrapVO;
import com.youyu.ai.interfaces.vo.ConversationVO;
import com.youyu.ai.interfaces.vo.ModelOptionVO;
import com.youyu.ai.interfaces.vo.MessageVO;
import com.youyu.ai.interfaces.vo.ToolCallVO;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.ContextTaskDecorator;
import com.youyu.framework.context.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 商城 AI 助理（用户端，C 端）。
 * <p>
 * 网关 {@code Path=/api/ai/**} + LOGIN + {@code StripPrefix=2}，本类只写短路径。
 * 会话归属一律取登录态 {@code UserContextHolder.requireUserId()}，不接客户端传入的 userId。
 * <p>
 * 发消息走 SSE：请求线程取好 userId，流式处理放到虚拟线程（MDC 用框架装饰器透传）。
 */
@Slf4j
@Tag(name = "商城 AI 助理", description = "登录用户的会话管理与流式问答")
@RestController
@RequestMapping("/conversation")
public class AiChatController {

    /** SSE 超时：30 分钟，足够长会话；超时后主动 complete，否则连接会挂着 */
    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L;

    /** 历史会话列表默认条数 */
    private static final int DEFAULT_LIST_LIMIT = 50;

    @Resource
    private AiChatApplicationService aiChatApplicationService;

    /** 历史详情里工具结果摘要的最大字符数；完整结果走明细接口 */
    @Value("${youyu.ai.tool.sse-result-max-chars:2048}")
    private int toolResultMaxChars = 2048;

    /** 虚拟线程执行器：SSE 里阻塞式遍历模型输出，用虚拟线程不占平台线程 */
    private final Executor virtualExecutor = task -> Thread.ofVirtual()
            .name("ai-sse-", 0)
            .start(ContextTaskDecorator.INSTANCE.decorate(task));

    @Operation(summary = "入口引导")
    @GetMapping("/bootstrap")
    public Result<BootstrapVO> bootstrap() {
        BootstrapVO vo = new BootstrapVO();
        vo.setAvailable(aiChatApplicationService.isAvailable());
        vo.setPresetQuestions(List.of(
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_PRODUCT),
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_SHIPPING),
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_SECKILL)));
        vo.setModels(aiChatApplicationService.availableModels().stream().map(ModelOptionVO::of).toList());
        return Result.success(vo);
    }

    @Operation(summary = "历史会话列表")
    @GetMapping("/list")
    public Result<List<ConversationVO>> listConversations() {
        long userId = UserContextHolder.requireUserId();
        return Result.success(aiChatApplicationService.listConversations(userId, DEFAULT_LIST_LIMIT).stream()
                .map(ConversationVO::of)
                .toList());
    }

    @Operation(summary = "会话详情")
    @GetMapping("/detail")
    public Result<List<MessageVO>> detail(@RequestParam("id") Long conversationId) {
        long userId = UserContextHolder.requireUserId();
        List<ChatMessage> messages = aiChatApplicationService.conversationDetail(userId, conversationId);
        Map<Long, TurnContextSnapshot> turnContexts =
                aiChatApplicationService.conversationTurnContexts(userId, conversationId);
        List<AiToolCall> calls = aiChatApplicationService.conversationToolCalls(userId, conversationId);
        Map<Long, List<ToolCallVO>> callsByTurn = new HashMap<>();
        for (AiToolCall call : calls) {
            callsByTurn.computeIfAbsent(call.getTurnId(), key -> new ArrayList<>())
                    .add(ToolCallVO.of(call, toolResultMaxChars));
        }
        return Result.success(messages.stream()
                .map(message -> MessageVO.of(message,
                        productIdOf(message.getTurnId(), turnContexts),
                        ChatMessage.ROLE_ASSISTANT.equals(message.getRole()) && message.getTurnId() != null
                                ? callsByTurn.getOrDefault(message.getTurnId(), List.of())
                                : List.of()))
                .toList());
    }

    private static Long productIdOf(Long turnId, Map<Long, TurnContextSnapshot> turnContexts) {
        if (turnId == null) {
            return null;
        }
        TurnContextSnapshot snapshot = turnContexts.get(turnId);
        return snapshot == null ? null : snapshot.productId();
    }

    @Operation(summary = "消息工具调用完整明细")
    @GetMapping("/message/tool-calls")
    public Result<List<ToolCallVO>> messageToolCalls(@RequestParam("messageId") Long messageId) {
        long userId = UserContextHolder.requireUserId();
        return Result.success(aiChatApplicationService.messageToolCalls(userId, messageId).stream()
                .map(ToolCallVO::of)
                .toList());
    }

    @Operation(summary = "删除会话")
    @PostMapping("/delete")
    public Result<Void> deleteConversation(@RequestParam("id") Long conversationId) {
        long userId = UserContextHolder.requireUserId();
        aiChatApplicationService.deleteConversation(userId, conversationId);
        return Result.success();
    }

    /**
     * 发送消息（SSE 流式）。
     * <p>
     * 事件帧：{@code meta} 会话身份（第一个事件，新会话由服务端随首条消息创建）/
     * {@code delta} 增量文本 / {@code reasoning_delta} 思考增量 /
     * {@code tool_call} 工具开始 / {@code tool_result} 工具结果 /
     * {@code sources} 引用来源 / {@code done} 完成 / {@code error} 错误。
     * userId 在请求线程先取好，避免虚拟线程里 ThreadLocal 丢失。
     */
    @Operation(summary = "发送消息（SSE）")
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody ChatSendRequest request) {
        long userId = UserContextHolder.requireUserId();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        emitter.onTimeout(() -> {
            log.warn("AI 助理 SSE 超时, conversationId={}", request.getConversationId());
            cancelled.set(true);
            emitter.complete();
        });
        emitter.onError(e -> cancelled.set(true));
        emitter.onCompletion(() -> cancelled.set(true));

        virtualExecutor.execute(() -> {
            try {
                aiChatApplicationService.streamMessage(userId, request,
                        event -> sendEvent(emitter, event, cancelled), cancelled::get);
            } catch (Exception e) {
                // 应用服务只抛异常不发 error 事件（避免首 token 前后重复发）：
                // 这里统一发一次，让客户端一定收到终止帧。
                log.warn("AI 助理 SSE 结束异常, conversationId={}, reason={}",
                        request.getConversationId(), e.getClass().getSimpleName());
                sendEvent(emitter, ChatStreamEvent.error(userMessageOf(e)), cancelled);
            } finally {
                emitter.complete();
            }
        });
        return emitter;
    }

    /** 把领域事件转成 SSE 帧；data 交给 Jackson 序列化，避免手拼 JSON 与手写转义 */
    private static void sendEvent(SseEmitter emitter, ChatStreamEvent event, AtomicBoolean cancelled) {
        Map<String, Object> payload = switch (event.type()) {
            case ChatStreamEvent.TYPE_META -> Map.of("conversationId", (Object) event.conversationId(),
                    "turnId", (Object) event.turnId());
            case ChatStreamEvent.TYPE_DELTA -> Map.of("text", (Object) StringUtil.orEmpty(event.text()));
            case ChatStreamEvent.TYPE_REASONING_DELTA ->
                    Map.of("text", (Object) StringUtil.orEmpty(event.text()));
            case ChatStreamEvent.TYPE_TOOL_CALL -> {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("callIndex", event.callIndex());
                data.put("toolCallId", event.toolCallId());
                data.put("toolName", event.toolName());
                data.put("arguments", event.arguments());
                yield data;
            }
            case ChatStreamEvent.TYPE_TOOL_RESULT -> {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("callIndex", event.callIndex());
                data.put("toolCallId", event.toolCallId());
                data.put("toolName", event.toolName());
                data.put("status", event.status());
                data.put("errorCode", event.errorCode());
                data.put("elapsedMs", event.elapsedMs());
                data.put("result", event.result());
                data.put("truncated", Boolean.TRUE.equals(event.truncated()));
                yield data;
            }
            case ChatStreamEvent.TYPE_SOURCES ->
                    Map.of("sources", (Object) (event.sources() == null ? List.of() : event.sources()));
            case ChatStreamEvent.TYPE_DONE -> {
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("answer", StringUtil.orEmpty(event.answer()));
                if (event.messageId() != null) {
                    data.put("messageId", event.messageId());
                }
                yield data;
            }
            case ChatStreamEvent.TYPE_ERROR -> Map.of("message", (Object) StringUtil.orEmpty(event.message()));
            default -> Map.of();
        };
        try {
            // SseEmitter.send 非线程安全；模型流与并行工具回调可能来自不同线程，这里串行发送
            synchronized (emitter) {
                emitter.send(SseEmitter.event().name(event.type())
                        .data(JacksonJsonUtil.toJson(payload), MediaType.APPLICATION_JSON));
            }
        } catch (Exception e) {
            // 客户端已断开：标记取消，让流式回调尽快中止模型生成并按 PARTIAL 保存已产生的半截内容
            cancelled.set(true);
            log.debug("AI 助理 SSE 客户端已断开: {}", e.getMessage());
        }
    }

    /**
     * 用户可见的错误文案：业务异常在构造时已经渲染好（本地码查字典、远端失败用下游原文），
     * 这里直接取；技术异常一律固定文案。
     */
    private static String userMessageOf(Exception e) {
        if (e instanceof com.youyu.ai.domain.model.AiStreamFailedException failed) {
            return userMessageOf(failed.getCauseException());
        }
        if (e instanceof YouyuException youyu) {
            return youyu.getMessage();
        }
        return I18N.msg(AiI18nKey.AI_UNAVAILABLE);
    }
}
