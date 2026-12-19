package com.youyu.ai.application.service;

import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.application.dto.ModelOption;
import com.youyu.ai.domain.model.*;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.*;
import com.youyu.ai.infrastructure.external.adapter.order.OrderContextProvider;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.cache.redis.RedisUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 商城 AI 助理用例编排（阶段 A / C 端）。
 * <p>
 * 会话与订单都按登录态归属：{@code userId} 一律由 Controller 从 UserContextHolder 取得后传入，
 * 本服务不读 ThreadLocal（SSE 异步线程里上下文会丢），也绝不信任客户端入参里的 userId。
 * <p>
 * 会话执行交给 {@link ConversationAgent}（ReactAgent 适配实现）：本类只负责会话业务规则、
 * 路由选择、同会话在途互斥、调用账本与消息落库的事务边界，不接触图框架的状态结构。
 */
@Slf4j
@Service
public class AiChatApplicationService {

    /** 会话标题长度上限 */
    private static final int TITLE_MAX_LENGTH = 200;

    /** 同会话互斥锁 key 前缀 */
    private static final String CONVERSATION_LOCK_PREFIX = "ai:chat:conversation:";

    /** 调用账本里的调用类型 */
    private static final String CALL_TYPE_CHAT = "chat";

    /** 注入系统提示的最近订单条数上限：只带摘要、按登录用户查询，避免整段订单历史进入模型上下文 */
    private static final int ORDER_CONTEXT_LIMIT = 10;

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
    private ModelCatalog modelCatalog;

    @Resource
    private ConversationAgent conversationAgent;

    @Resource
    private ConversationStateStore conversationStateStore;

    @Resource
    private TransactionTemplate transactionTemplate;

    @Resource
    private OrderContextProvider orderContextProvider;

    @Value("${youyu.ai.call-log.content-enabled:false}")
    private boolean logContent;

    @Value("${youyu.ai.call-log.content-max-length:2000}")
    private int contentMaxLength;

    // ==================== 会话 CRUD ====================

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
     * <p>
     * 与发消息共用会话锁，且锁覆盖到事务提交完成才释放；Agent 状态清理放在提交后执行，
     * 避免回滚的删除留下已清理的状态。
     */
    public void deleteConversation(Long userId, Long conversationId) {
        String lockKey = conversationLockKey(conversationId);
        // 与发消息共用会话锁（watchdog 续期，覆盖到事务提交及状态清理完成）；抢不到锁说明同会话正在生成或删除
        Boolean acquired = RedisUtil.attemptInWatchdogLock(lockKey, () -> {
            requireOwned(userId, conversationId);
            List<String> requestIds = chatMessageRepository.listRequestIds(conversationId);
            transactionTemplate.executeWithoutResult(status -> {
                conversationRepository.softDelete(conversationId, userId);
                chatMessageRepository.deleteByConversation(conversationId);
                callRecordRepository.clearContent(requestIds);
            });
            String threadId = ConversationAgent.threadId(userId, conversationId);
            try {
                conversationStateStore.clear(threadId);
            } catch (Exception e) {
                log.warn("清理 AI 会话状态失败: threadId={}", threadId, e);
            }
            return Boolean.TRUE;
        }, () -> Boolean.FALSE);
        if (!Boolean.TRUE.equals(acquired)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_CONVERSATION_BUSY);
        }
    }

    /**
     * 要求会话归属于用户：不存在或归属于其他用户抛无权。
     * @param userId 登录用户 ID
     * @param conversationId 会话 ID
     * @return 会话实例
     */
    private Conversation requireOwned(Long userId, Long conversationId) {
        return conversationRepository.findByIdAndUser(conversationId, userId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AiI18nKey.AI_CONVERSATION_FORBIDDEN));
    }

    // ==================== 发消息（SSE 流式） ====================

    /**
     * 发送一条消息并以流式事件回调推进。事件类型见 {@link ChatStreamEvent}。
     * <p>
     * 该方法在虚拟线程里执行（SSE 请求线程）。模型执行与数据库保存使用独立的异常边界：
     * 模型成功后的保存异常不会进入「模型断流」分支再次保存回答。
     *
     * @param userId  登录用户 ID（Controller 线程取好传入）
     * @param request 消息入参（含可选 productId）
     * @param onEvent 事件回调（按到达顺序调用）
     */
    public void streamMessage(Long userId, ChatSendRequest request, Consumer<ChatStreamEvent> onEvent) {
        // 先只读解析目标：模型/提供商配置错误时直接失败，不建会话、不落消息、不发 meta
        ResolvedTarget resolved = resolveTarget(request.getModelId());
        Long existingId = request.getConversationId();
        Long conversationId = existingId != null ? existingId
                : conversationRepository.save(Conversation.create(userId,
                        StringUtil.truncate(request.getText(), TITLE_MAX_LENGTH)));
        String lockKey = conversationLockKey(conversationId);
        // 同会话互斥：watchdog 续期覆盖整条流式回答（模型耗时不可预估）；抢不到锁直接拒绝
        Boolean acquired = RedisUtil.attemptInWatchdogLock(lockKey, () -> {
            if (existingId != null) {
                requireOwned(userId, conversationId);
            }
            doStreamMessage(userId, conversationId, request, resolved, onEvent);
            return Boolean.TRUE;
        }, () -> Boolean.FALSE);
        if (!Boolean.TRUE.equals(acquired)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AiI18nKey.AI_CONVERSATION_BUSY);
        }
    }

    private String conversationLockKey(Long conversationId) {
        return CONVERSATION_LOCK_PREFIX + conversationId;
    }

    private void doStreamMessage(Long userId, Long conversationId, ChatSendRequest request,
                                 ResolvedTarget resolved, Consumer<ChatStreamEvent> onEvent) {
        // 第一个事件先回话身份：新会话的客户端从这里拿真实 id，之后续聊都带它
        onEvent.accept(ChatStreamEvent.meta(conversationId));

        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = TraceIdGenerator.getCurFullTraceId();
        Long productId = request.getProductId();
        String userText = request.getText();

        // 用户消息立即落库并关联本次 requestId（删会话清账本正文时可覆盖首段输出前失败的调用）
        chatMessageRepository.save(ChatMessage.userMessage(conversationId, userId, userText, productId, requestId));

        ChatTarget target = resolved.target();
        AiProviderConfig primary = resolved.provider();
        String systemPrompt = systemPrompt(userId, productId);
        String primaryModel = target.modelOrDefault(primary.getModel());

        // 开流前插入 RUNNING 账本（正文受调用日志开关控制）
        persist(() -> callRecordRepository.save(AiCallRecord.running(requestId, userId,
                AiScene.PRODUCT_QA.getCode(), primary.getProviderCode(), CALL_TYPE_CHAT,
                primaryModel, contentOf(systemPrompt + "\n用户：" + userText), traceId)));

        ChatRunRequest runRequest = new ChatRunRequest(userId, conversationId, requestId, userText, productId,
                systemPrompt, target, resolved.policy());
        ChatRunResult result;
        try {
            result = conversationAgent.stream(runRequest, onEvent);
        } catch (RuntimeException e) {
            handleStreamFailure(e, requestId, conversationId, userId, productId, primary, primaryModel,
                    startTime, traceId);
            // error 事件由接口层统一发出（首 token 前/后客户端都只认 event: error），这里只抛异常
            throw e;
        }

        long costTime = System.currentTimeMillis() - startTime;
        try {
            saveAssistantMessage(conversationId, userId, productId, result.answer(), result.meta(), costTime, requestId);
        } catch (RuntimeException saveError) {
            // 模型已完整成功：账本仍按真实成功与费用结算，不回退为模型失败，也不重复保存回答
            persist(() -> settle(requestId, AiCallRecord.STATUS_SUCCESS, result.meta(), costTime, null, result.answer()));
            log.error("AI 会话回答保存失败: conversationId={}, requestId={}, traceId={}",
                    conversationId, requestId, traceId, saveError);
            throw saveError;
        }
        persist(() -> settle(requestId, AiCallRecord.STATUS_SUCCESS, result.meta(), costTime, null, result.answer()));

        // 来源事件（首版无检索，固定空数组；阶段 B 由 RAG 填充）
        onEvent.accept(ChatStreamEvent.sources(NO_SOURCES));
        onEvent.accept(ChatStreamEvent.done(result.answer()));
    }

    /** 模型执行失败：吐过字按 PARTIAL 保存半截回答，首段输出前失败按 FAIL 记账且不增加轮数 */
    private void handleStreamFailure(RuntimeException e, String requestId, Long conversationId, Long userId,
                                     Long productId, AiProviderConfig primary, String primaryModel,
                                     long startTime, String traceId) {
        long costTime = System.currentTimeMillis() - startTime;
        if (e instanceof AiStreamAbortedException aborted) {
            ChatRunMeta meta = aborted.getMeta();
            persist(() -> settle(requestId, AiCallRecord.STATUS_PARTIAL, meta, costTime, errorCodeOf(e), aborted.getAnswer()));
            try {
                saveAssistantMessage(conversationId, userId, productId, aborted.getAnswer(), meta, costTime, requestId);
            } catch (RuntimeException saveError) {
                log.error("AI 半截回答保存失败: conversationId={}, requestId={}, traceId={}",
                        conversationId, requestId, traceId, saveError);
            }
            return;
        }
        // 首段输出前失败：账本维持开流时记录的主提供商与模型，token 记 0
        ChatRunMeta failMeta = new ChatRunMeta(primary.getProviderCode(), primaryModel,
                primary.getInputPricePer1k(), primary.getOutputPricePer1k(), 0, 0);
        persist(() -> settle(requestId, AiCallRecord.STATUS_FAIL, failMeta, costTime, errorCodeOf(e), null));
    }

    /** 商品锚点段落模板：{productId} 为商品编号 */
    private static final String PRODUCT_ANCHOR_SECTION = "\n当前用户询问的商品 ID：%d（只能基于该商品回答，不要切换到别的商品）";

    /** 系统提示词模板：角色定位 + 回答规则，{productAnchor} 为可选商品锚点段落 */
    private static final PromptTemplate SYSTEM_PROMPT_TEMPLATE = PromptTemplate.builder()
            .template("""
                    你是商城的 AI 助理，只回答与本商城商品、平台规则、用户本人订单相关的问题。
                    不报实时价格、不承诺发货时间、不使用绝对化用语；没有依据就说没查到，不要编造。
                    {productAnchor}""")
            .build();

    /**
     * 本轮的系统提示：只放「怎么回答」的规则、商品锚点，以及登录用户本人的最近订单摘要。
     * <p>
     * 会话历史不拼进这里——它在 Agent 状态里作为 user/assistant 消息；
     * 阶段 B/C/D 的检索片段、工具结果、摘要同样走消息列表，不往这段字符串里堆。
     * 订单摘要属于本轮受控上下文：按登录用户查询、字段白名单、只拼进本轮请求，不写入状态或消息表。
     */
    private String systemPrompt(Long userId, Long productId) {
        Map<String, Object> vars = new HashMap<>();
        vars.put("productAnchor", productId != null
                ? PRODUCT_ANCHOR_SECTION.formatted(productId)
                : "");
        String base = SYSTEM_PROMPT_TEMPLATE.render(vars);
        String orderContext = userId == null
                ? ""
                : orderContextProvider.buildOrderContext(userId, ORDER_CONTEXT_LIMIT);
        return orderContext.isEmpty() ? base : base + orderContext;
    }

    private ChatTarget resolveTarget() {
        AiSceneRoute sceneRoute = sceneRouteCatalog.find(AiScene.PRODUCT_QA.getCode());
        AiSceneRoute defaultRoute = sceneRouteCatalog.find(AiScene.DEFAULT.getCode());
        return SceneRoutePolicy.resolve(AiScene.PRODUCT_QA, sceneRoute, defaultRoute);
    }

    /**
     * 解析本轮执行目标：
     * <ul>
     *   <li>传了 modelId：必须是对应提供商可用的启用模型，按模型配置取模型与上下文/摘要策略；</li>
     *   <li>没传：沿用场景路由兜底（自动模型路由后续再做），若 provider+实际模型命中了模型配置则沿用其策略，否则用默认策略。</li>
     * </ul>
     */
    private ResolvedTarget resolveTarget(Long modelId) {
        ChatTarget sceneTarget = resolveTarget();
        if (modelId != null) {
            AiModelConfig model = modelCatalog.findEnabledChat(modelId)
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                            AiI18nKey.AI_MODEL_NOT_AVAILABLE));
            AiProviderConfig provider = providerCatalog.require(model.getProviderCode());
            ChatTarget target = new ChatTarget(provider.getProviderCode(), model.getModelCode(),
                    sceneTarget.temperature(), sceneTarget.maxTokens(), sceneTarget.fallbackCode());
            return new ResolvedTarget(target, provider, ConversationPolicy.of(model));
        }
        AiProviderConfig provider = providerCatalog.require(sceneTarget.providerCode());
        String model = sceneTarget.modelOrDefault(provider.getModel());
        ConversationPolicy policy = modelCatalog.findEnabledChatByProviderAndModel(provider.getProviderCode(), model)
                .map(ConversationPolicy::of)
                .orElseGet(ConversationPolicy::defaults);
        return new ResolvedTarget(sceneTarget, provider, policy);
    }

    /** 解析结果：目标参数 + 提供商配置 + 模型级策略 */
    private record ResolvedTarget(ChatTarget target, AiProviderConfig provider, ConversationPolicy policy) {
    }

    /** 助手消息落库 + 会话轮数递增：同一短事务，整个流式调用不持有数据库事务 */
    private void saveAssistantMessage(Long conversationId, Long userId, Long productId, String answer,
                                      ChatRunMeta meta, long costTime, String requestId) {
        ChatMessage message = ChatMessage.assistantMessage(conversationId, userId, answer, productId,
                JacksonJsonUtil.toJson(NO_SOURCES), meta.promptTokens(), meta.completionTokens(), costTime, requestId);
        transactionTemplate.executeWithoutResult(status -> {
            chatMessageRepository.save(message);
            conversationRepository.touchAfterMessage(conversationId, userId);
        });
    }

    private void settle(String requestId, int status, ChatRunMeta meta, long costTime,
                        String errorCode, String responseContent) {
        callRecordRepository.settle(requestId, new CallSettlement(status, meta.promptTokens(),
                meta.completionTokens(), meta.costMicros(), costTime, meta.providerCode(), meta.model(),
                errorCode, contentOf(responseContent)));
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
        if (e instanceof AiStreamAbortedException aborted) {
            // 记底层原因（超时/断连的类型），而不是异常壳的类名
            return aborted.getCause() != null
                    ? aborted.getCause().getClass().getSimpleName()
                    : "STREAM_ABORTED";
        }
        return e instanceof YouyuException youyu ? youyu.code() : e.getClass().getSimpleName();
    }

    /** 调用日志正文：默认不记录，开启后按长度截断。只作用于账本，不作用于聊天记录 */
    private String contentOf(String content) {
        if (!logContent || content == null) {
            return null;
        }
        return StringUtil.truncate(content, contentMaxLength);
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

    /** H5 可选模型列表：只返回启用且所属提供商可用的模型 */
    public List<ModelOption> availableModels() {
        List<ModelOption> options = new ArrayList<>();
        for (AiModelConfig model : modelCatalog.listEnabledChat()) {
            try {
                providerCatalog.require(model.getProviderCode());
            } catch (RuntimeException e) {
                continue;
            }
            ModelOption option = new ModelOption();
            option.setId(model.getId());
            option.setProviderCode(model.getProviderCode());
            option.setModelCode(model.getModelCode());
            option.setDisplayName(model.getDisplayName());
            option.setContextWindowTokens(model.getContextWindowTokens());
            options.add(option);
        }
        return options;
    }
}