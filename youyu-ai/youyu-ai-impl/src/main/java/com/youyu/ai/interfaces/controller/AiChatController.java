package com.youyu.ai.interfaces.controller;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.dto.ConversationCreateRequest;
import com.youyu.ai.application.service.AiChatApplicationService;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.interfaces.vo.BootstrapVO;
import com.youyu.ai.interfaces.vo.ConversationVO;
import com.youyu.ai.interfaces.vo.MessageVO;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.model.Result;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.validator.ValidateException;
import com.youyu.framework.context.ContextTaskDecorator;
import com.youyu.framework.context.UserContextHolder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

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

    /** 虚拟线程执行器：SSE 里阻塞式遍历模型输出，用虚拟线程不占平台线程 */
    private final Executor virtualExecutor = task -> Thread.ofVirtual()
            .name("ai-sse-", 0)
            .start(ContextTaskDecorator.INSTANCE.decorate(task));

    @Operation(summary = "入口引导")
    @GetMapping("/bootstrap")
    public Result<BootstrapVO> bootstrap() {
        BootstrapVO vo = new BootstrapVO();
        vo.setAvailable(aiChatApplicationService.isAvailable());
        vo.setTurnLimit(aiChatApplicationService.turnLimit());
        vo.setPresetQuestions(List.of(
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_PRODUCT),
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_SHIPPING),
                I18N.msg(AiI18nKey.AI_PRESET_QUESTION_SECKILL)));
        return Result.success(vo);
    }

    @Operation(summary = "新建会话")
    @PostMapping("/create")
    public Result<Long> createConversation(@RequestBody ConversationCreateRequest request) {
        long userId = UserContextHolder.requireUserId();
        return Result.success(aiChatApplicationService.createConversation(userId, request));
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
        return Result.success(aiChatApplicationService.conversationDetail(userId, conversationId).stream()
                .map(MessageVO::of)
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
     * 事件帧：{@code delta} 增量文本 / {@code sources} 引用来源 / {@code done} 完成 / {@code error} 错误。
     * userId 在请求线程先取好，避免虚拟线程里 ThreadLocal 丢失。
     */
    @Operation(summary = "发送消息（SSE）")
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@Valid @RequestBody ChatSendRequest request) {
        long userId = UserContextHolder.requireUserId();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        emitter.onTimeout(() -> {
            log.warn("AI 助理 SSE 超时, conversationId={}", request.getConversationId());
            emitter.complete();
        });

        virtualExecutor.execute(() -> {
            try {
                aiChatApplicationService.streamMessage(userId, request, event -> sendEvent(emitter, event));
            } catch (Exception e) {
                // 应用服务只抛异常不发 error 事件（避免首 token 前后重复发）：
                // 这里统一发一次，让客户端一定收到终止帧。
                log.warn("AI 助理 SSE 结束异常, conversationId={}, reason={}",
                        request.getConversationId(), e.getClass().getSimpleName());
                sendEvent(emitter, ChatStreamEvent.error(userMessageOf(e)));
            } finally {
                emitter.complete();
            }
        });
        return emitter;
    }

    /** 把领域事件转成 SSE 帧；data 交给 Jackson 序列化，避免手拼 JSON 与手写转义 */
    private void sendEvent(SseEmitter emitter, ChatStreamEvent event) {
        Map<String, Object> payload = switch (event.type()) {
            case ChatStreamEvent.TYPE_DELTA -> Map.of("text", (Object) orEmpty(event.text()));
            case ChatStreamEvent.TYPE_SOURCES ->
                    Map.of("sources", (Object) (event.sources() == null ? List.of() : event.sources()));
            case ChatStreamEvent.TYPE_DONE -> Map.of("answer", (Object) orEmpty(event.answer()));
            case ChatStreamEvent.TYPE_ERROR -> Map.of("message", (Object) orEmpty(event.message()));
            default -> Map.of();
        };
        try {
            emitter.send(SseEmitter.event().name(event.type())
                    .data(JacksonJsonUtil.toJson(payload), MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            // 客户端已断开：吞掉发送异常，让应用服务继续落库（回答已生成，不能丢账本）
            log.debug("AI 助理 SSE 客户端已断开: {}", e.getMessage());
        }
    }

    /** 用户可见的错误文案：业务异常透传（写给人看），技术异常一律固定文案 */
    private String userMessageOf(Exception e) {
        if (e instanceof DomainException || e instanceof ValidateException
                || e instanceof IllegalArgumentException) {
            return e.getMessage();
        }
        return I18N.msg(AiI18nKey.AI_UNAVAILABLE);
    }

    private String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
