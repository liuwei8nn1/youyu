package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.dto.ConversationCreateRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatRequest;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.model.StreamChunk;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatGateway;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.domain.service.SceneRoutePolicy;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 商城 AI 助理用例编排（阶段 A / C 端）。
 * <p>
 * 会话与订单都按登录态归属：{@code userId} 一律由 Controller 从 UserContextHolder 取得后传入，
 * 本服务不读 ThreadLocal（SSE 异步线程里上下文会丢），也绝不信任客户端入参里的 userId。
 * <p>
 * 发消息走流式：开流前插 RUNNING 账本 → 边转发边累加 token → 结束结算 SUCCESS / PARTIAL / FAIL。
 * 重试只在首 token 之前有意义，吐过字再重试会让用户看到两段回答。
 */
@Slf4j
@Service
public class AiChatApplicationService {

    /** 默认会话轮数上限，可由配置覆盖 */
    private static final int DEFAULT_TURN_LIMIT = 20;

    /** 会话标题长度上限 */
    private static final int TITLE_MAX_LENGTH = 200;

    /**
     * 拼进上下文的最近消息条数（不含当前这条）。
     * <p>
     * 阶段 A 只做「最近 N 条」的基础版本，保证多轮真的成立（问完 A 再问「还有别的颜色吗」能接上）；
     * 阶段 D 再换成「摘要 + 滑窗 + 阈值控制」，那时这里会被 AI-21 的病态长会话策略替代。
     */
    private static final int CONTEXT_MESSAGE_LIMIT = 10;

    /** 调用账本里的调用类型 */
    private static final String CALL_TYPE_CHAT = "chat";

    /**
     * 首版无资料库检索，引用来源为空列表（阶段 B 由 RAG 填充）。
     * <p>
     * 用对象列表而不是 JSON 字符串：事件与接口层统一交给 Jackson 序列化，
     * 避免手拼 JSON、手写转义（控制字符会转义漏，产生非法 JSON）。
     */
    private static final List<Object> NO_SOURCES = List.of();

    @Resource
    private ConversationRepository conversationRepository;

    @Resource
    private ChatMessageRepository chatMessageRepository;

    @Resource
    private AiCallRecordRepository callRecordRepository;

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private SceneRouteCatalog sceneRouteCatalog;

    @Resource
    private ChatGateway chatGateway;

    @Value("${youyu.ai.conversation.turn-limit:" + DEFAULT_TURN_LIMIT + "}")
    private int turnLimit;

    @Value("${youyu.ai.call-log.content-enabled:false}")
    private boolean logContent;

    @Value("${youyu.ai.call-log.content-max-length:2000}")
    private int contentMaxLength;

    // ==================== 会话 CRUD ====================

    /** 新建会话；userId 来自登录态 */
    public Long createConversation(Long userId, ConversationCreateRequest request) {
        String title = StringUtils.hasText(request.getTitle())
                ? trimTo(request.getTitle(), TITLE_MAX_LENGTH)
                : I18N.msg(AiI18nKey.AI_CONVERSATION_DEFAULT_TITLE);
        return conversationRepository.save(Conversation.create(userId, title));
    }

    /** 历史会话列表；userId 来自登录态 */
    public List<Conversation> listConversations(Long userId, int limit) {
        return conversationRepository.listByUser(userId, limit);
    }

    /** 会话详情（含完整消息流）；跨用户访问抛无权 */
    public List<ChatMessage> conversationDetail(Long userId, Long conversationId) {
        requireOwned(userId, conversationId);
        return chatMessageRepository.listByConversation(conversationId);
    }

    /**
     * 删除会话：会话软删 + 消息物理删 + 抹掉账本里的对话正文，同一事务。
     * 账本其余元数据（时间、用户、场景、模型、token、成本、耗时、状态、错误码、trace）保留，供统计。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteConversation(Long userId, Long conversationId) {
        requireOwned(userId, conversationId);
        List<String> requestIds = chatMessageRepository.listRequestIds(conversationId);
        conversationRepository.softDelete(conversationId, userId);
        chatMessageRepository.deleteByConversation(conversationId);
        callRecordRepository.clearContent(requestIds);
    }

    private Conversation requireOwned(Long userId, Long conversationId) {
        return conversationRepository.findByIdAndUser(conversationId, userId)
                .orElseThrow(() -> new DomainException(I18N.msg(AiI18nKey.AI_CONVERSATION_FORBIDDEN)));
    }

    // ==================== 发消息（SSE 流式） ====================

    /**
     * 发送一条消息并以流式事件回调推进。事件类型见 {@link ChatStreamEvent}。
     * <p>
     * 该方法在虚拟线程里执行（SSE 请求线程），阻塞式遍历模型输出；每收到片段立即回调 onEvent。
     *
     * @param userId  登录用户 ID（Controller 线程取好传入）
     * @param request 消息入参（含可选 productId）
     * @param onEvent 事件回调（按到达顺序调用）
     */
    public void streamMessage(Long userId, ChatSendRequest request, Consumer<ChatStreamEvent> onEvent) {
        Conversation conversation = requireOwned(userId, request.getConversationId());
        if (conversation.getTurnCount() >= turnLimit) {
            throw new DomainException(I18N.msg(AiI18nKey.AI_CONVERSATION_TURN_LIMIT));
        }

        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long productId = request.getProductId();
        String userText = request.getText();

        // 历史上下文要在落库当前消息之前取，避免把「本条提问」重复拼两次
        List<ChatMessage> history = chatMessageRepository.listRecent(conversation.getId(), CONTEXT_MESSAGE_LIMIT);

        // 用户消息立即落库：聊天记录是业务数据，存原文，不受「调用日志正文」开关影响
        chatMessageRepository.save(ChatMessage.userMessage(conversation.getId(), userId, userText, productId));

        // 解析场景路由与提供商（未配置属于配置错误，没有真正发起调用，不记账）
        ChatTarget target = resolveTarget();
        AiProviderConfig primary = providerCatalog.require(target.providerCode());
        String prompt = buildPrompt(history, userText, productId);

        // 开流前插入 RUNNING 账本（正文受调用日志开关控制）
        persist(() -> callRecordRepository.save(AiCallRecord.running(requestId, userId,
                AiScene.PRODUCT_QA.getCode(), primary.getProviderCode(), CALL_TYPE_CHAT,
                modelOf(target, primary), contentOf(prompt), traceId)));

        StringBuilder answer = new StringBuilder();
        final int[] promptTokens = { 0 };
        final int[] completionTokens = { 0 };
        final boolean[] firstTokenSeen = { false };
        final AiProviderConfig[] used = { primary };

        try {
            // 首 token 之前可用 fallback；吐字之后不能重试，否则用户看到两段回答
            try {
                streamFrom(primary, target, prompt, firstTokenSeen, answer, promptTokens, completionTokens, onEvent);
            } catch (RuntimeException firstAttempt) {
                if (firstTokenSeen[0]) {
                    throw firstAttempt;
                }
                AiProviderConfig fallback = fallbackOf(target, primary);
                if (fallback == null) {
                    throw firstAttempt;
                }
                log.warn("AI 助理主提供商失败，首 token 前切降级: primary={} fallback={}",
                        primary.getProviderCode(), fallback.getProviderCode());
                used[0] = fallback;
                streamFrom(fallback, target, prompt, firstTokenSeen, answer, promptTokens, completionTokens, onEvent);
            }

            long costTime = System.currentTimeMillis() - startTime;
            String fullAnswer = answer.toString();

            settle(requestId, AiCallRecord.STATUS_SUCCESS, used[0], promptTokens[0], completionTokens[0],
                    costTime, null, fullAnswer);
            saveAssistantMessage(conversation, userId, productId, fullAnswer, promptTokens[0],
                    completionTokens[0], costTime, requestId);

            // 来源事件（首版无检索，固定空数组；阶段 B 由 RAG 填充）
            onEvent.accept(ChatStreamEvent.sources(NO_SOURCES));
            onEvent.accept(ChatStreamEvent.done(fullAnswer));
        } catch (RuntimeException e) {
            long costTime = System.currentTimeMillis() - startTime;
            String partialAnswer = answer.toString();
            String errorCode = errorCodeOf(e);

            if (firstTokenSeen[0]) {
                // 已经吐字：用户看到了半截，按 PARTIAL 结算并保留半截回答，历史里对得上
                settle(requestId, AiCallRecord.STATUS_PARTIAL, used[0], promptTokens[0], completionTokens[0],
                        costTime, errorCode, partialAnswer);
                saveAssistantMessage(conversation, userId, productId, partialAnswer, promptTokens[0],
                        completionTokens[0], costTime, requestId);
            } else {
                settle(requestId, AiCallRecord.STATUS_FAIL, used[0], promptTokens[0], completionTokens[0],
                        costTime, errorCode, null);
            }
            // error 事件由接口层统一发出（首 token 前/后客户端都只认 event: error），这里只抛异常
            throw e;
        }
    }

    /** 从某个提供商拉流，把片段转成 delta 事件；首 token 标记与 usage 累加在闭包里完成 */
    private void streamFrom(AiProviderConfig config, ChatTarget target, String prompt,
                            boolean[] firstTokenSeen, StringBuilder answer, int[] promptTokens,
                            int[] completionTokens, Consumer<ChatStreamEvent> onEvent) {
        ChatRequest chatRequest = new ChatRequest(modelOf(target, config), target.temperature(),
                target.maxTokens(), prompt);
        chatGateway.chatStream(config, chatRequest, chunk -> {
            if (chunk.hasText()) {
                firstTokenSeen[0] = true;
                answer.append(chunk.text());
                onEvent.accept(ChatStreamEvent.delta(chunk.text()));
            }
            accumulate(chunk, promptTokens, completionTokens);
        });
    }

    /**
     * 首版上下文：系统提示 + 可选商品锚点 + 最近 {@value #CONTEXT_MESSAGE_LIMIT} 条历史 + 本条提问。
     * <p>
     * 阶段 B/C/D 在此叠加检索片段、工具结果、摘要与滑窗。
     */
    private String buildPrompt(List<ChatMessage> history, String userText, Long productId) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是商城的 AI 助理，只回答与本商城商品、平台规则、用户本人订单相关的问题。\n");
        prompt.append("不报实时价格、不承诺发货时间、不使用绝对化用语；没有依据就说没查到，不要编造。\n\n");
        if (productId != null) {
            prompt.append("当前用户询问的商品 ID：").append(productId)
                    .append("（只能基于该商品回答，不要切换到别的商品）\n\n");
        }
        if (!history.isEmpty()) {
            prompt.append("以下是本次会话的最近对话，仅在需要时参考：\n");
            for (ChatMessage message : history) {
                if (!StringUtils.hasText(message.getContent())) {
                    continue;
                }
                prompt.append(ChatMessage.ROLE_USER.equals(message.getRole()) ? "用户：" : "助理：")
                        .append(message.getContent()).append('\n');
            }
            prompt.append('\n');
        }
        prompt.append("用户：").append(userText).append("\n\n助理：");
        return prompt.toString();
    }

    /** 场景指定了模型就用场景的，否则用提供商默认模型 */
    private String modelOf(ChatTarget target, AiProviderConfig config) {
        return StringUtils.hasText(target.model()) ? target.model() : config.getModel();
    }

    private ChatTarget resolveTarget() {
        AiSceneRoute sceneRoute = sceneRouteCatalog.find(AiScene.PRODUCT_QA.getCode());
        AiSceneRoute defaultRoute = sceneRouteCatalog.find(AiScene.DEFAULT.getCode());
        return SceneRoutePolicy.resolve(AiScene.PRODUCT_QA, sceneRoute, defaultRoute);
    }

    private AiProviderConfig fallbackOf(ChatTarget target, AiProviderConfig primary) {
        if (!StringUtils.hasText(target.fallbackCode())
                || target.fallbackCode().equals(primary.getProviderCode())) {
            return null;
        }
        try {
            return providerCatalog.require(target.fallbackCode());
        } catch (RuntimeException e) {
            log.warn("降级提供商不可用: {}", target.fallbackCode());
            return null;
        }
    }

    private void accumulate(StreamChunk chunk, int[] promptTokens, int[] completionTokens) {
        if (chunk.promptTokens() != null && chunk.promptTokens() > 0) {
            promptTokens[0] = chunk.promptTokens();
        }
        if (chunk.completionTokens() != null && chunk.completionTokens() > 0) {
            completionTokens[0] = chunk.completionTokens();
        } else if (chunk.hasText()) {
            // 厂商末块没回 usage 时按片段累加兜底（粗粒度，不估算单个汉字 token）
            completionTokens[0] += 1;
        }
    }

    /** 助手消息落库 + 会话轮数递增 */
    private void saveAssistantMessage(Conversation conversation, Long userId, Long productId, String answer,
                                      int promptTokens, int completionTokens, long costTime, String requestId) {
        chatMessageRepository.save(ChatMessage.assistantMessage(conversation.getId(), userId, answer,
                productId, JacksonJsonUtil.toJson(NO_SOURCES), promptTokens, completionTokens,
                costTime, requestId));
        conversationRepository.touchAfterMessage(conversation.getId(), userId);
    }

    private void settle(String requestId, int status, AiProviderConfig actual, int promptTokens,
                        int completionTokens, long costTime, String errorCode, String responseContent) {
        long costMicros = AiCallRecord.costMicros(promptTokens, completionTokens,
                actual.getInputPricePer1k(), actual.getOutputPricePer1k());
        persist(() -> callRecordRepository.settle(requestId, new CallSettlement(status, promptTokens,
                completionTokens, costMicros, costTime, actual.getProviderCode(), actual.getModel(),
                errorCode, contentOf(responseContent))));
    }

    /** 记账失败不影响用户请求 */
    private void persist(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.error("AI 调用记账失败", e);
        }
    }

    /** 业务异常用错误码，技术异常用异常类名；账本里只留可分类的短标识 */
    private String errorCodeOf(RuntimeException e) {
        return e instanceof DomainException domain ? domain.getCode() : e.getClass().getSimpleName();
    }

    /** 调用日志正文：默认不记录，开启后按长度截断。只作用于账本，不作用于聊天记录 */
    private String contentOf(String content) {
        if (!logContent || content == null) {
            return null;
        }
        return content.length() <= contentMaxLength ? content : content.substring(0, contentMaxLength);
    }

    private String trimTo(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    /** bootstrap：入口可用性由后端下发，前端不硬编码 */
    public boolean isAvailable() {
        try {
            ChatTarget target = resolveTarget();
            providerCatalog.require(target.providerCode());
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public int turnLimit() {
        return turnLimit;
    }
}
