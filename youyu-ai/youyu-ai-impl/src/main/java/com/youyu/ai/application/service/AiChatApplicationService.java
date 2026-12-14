package com.youyu.ai.application.service;

import com.alibaba.cloud.ai.graph.OverAllState;
import com.alibaba.cloud.ai.graph.RunnableConfig;
import com.alibaba.cloud.ai.graph.checkpoint.BaseCheckpointSaver;
import com.youyu.ai.application.dto.ChatSendRequest;
import com.youyu.ai.api.constant.AiI18nKey;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.CallSettlement;
import com.youyu.ai.domain.model.ChatMessage;
import com.youyu.ai.domain.model.ChatStreamEvent;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.ai.domain.model.Conversation;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.repository.ChatMessageRepository;
import com.youyu.ai.domain.repository.ConversationRepository;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.domain.service.SceneRoutePolicy;
import com.youyu.ai.infrastructure.external.adapter.graph.AiStreamAbortedException;
import com.youyu.ai.infrastructure.external.adapter.graph.ConversationGraphFactory;
import com.youyu.ai.infrastructure.external.adapter.graph.GraphKeys;
import com.youyu.ai.infrastructure.external.adapter.graph.StreamSinkRegistry;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.AssertBusiness;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.JacksonJsonUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 商城 AI 助理用例编排（阶段 A / C 端）。
 * <p>
 * 会话与订单都按登录态归属：{@code userId} 一律由 Controller 从 UserContextHolder 取得后传入，
 * 本服务不读 ThreadLocal（SSE 异步线程里上下文会丢），也绝不信任客户端入参里的 userId。
 * <p>
 * 执行交给会话图（{@link ConversationGraphFactory}）：本类只负责"读历史 → 建 state → 发起运行 →
 * 读回结果 → 落两本账"。模型调用、降级重试、上下文窗口都在图节点里；
 * 将来加工具、加人机交互中断，改图不改这里。
 */
@Slf4j
@Service
public class AiChatApplicationService {

    /** 默认会话轮数上限，可由配置覆盖 */
    private static final int DEFAULT_TURN_LIMIT = 20;

    /** 会话标题长度上限 */
    private static final int TITLE_MAX_LENGTH = 200;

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
    private ConversationGraphFactory conversationGraphFactory;

    @Resource
    private StreamSinkRegistry streamSinkRegistry;

    @Resource
    private ObjectProvider<BaseCheckpointSaver> checkpointSaver;

    @Value("${youyu.ai.conversation.turn-limit:" + DEFAULT_TURN_LIMIT + "}")
    private int turnLimit;

    @Value("${youyu.ai.conversation.context-messages:10}")
    private int contextMessages;

    @Value("${youyu.ai.call-log.content-enabled:false}")
    private boolean logContent;

    @Value("${youyu.ai.call-log.content-max-length:2000}")
    private int contentMaxLength;

    // ==================== 会话 CRUD ====================

    /**
     * 首条消息隐式建会话：标题取首条消息截断。
     * <p>
     * 没有「新建会话」接口——前端点"新会话"只是本地状态，没发消息就不会产生空会话。
     *
     * TODO 标题生成后续接 LLM：首轮回答结束后异步用小模型按对话内容起标题，覆盖这里的截断文本
     * （首版先用截断标题，可读够用；LLM 版要注意失败静默回落，不能影响问答主链路）。
     */
    private Long createConversation(Long userId, String firstText) {
        return conversationRepository.save(
                Conversation.create(userId, StringUtil.truncate(firstText, TITLE_MAX_LENGTH)));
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
     * <p>
     * 检查点释放是外部 IO 且不随本事务回滚，放到提交后再做：回滚的删除不该留下已释放的现场。
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteConversation(Long userId, Long conversationId) {
        requireOwned(userId, conversationId);
        List<String> requestIds = chatMessageRepository.listRequestIds(conversationId);
        conversationRepository.softDelete(conversationId, userId);
        chatMessageRepository.deleteByConversation(conversationId);
        callRecordRepository.clearContent(requestIds);
        // 一个会话的检查点按运行（请求）拆开存，会话删了这些运行也不会再被恢复，逐个释放
        Runnable releases = () -> requestIds.forEach(this::releaseCheckpoint);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    releases.run();
                }
            });
        } else {
            // 无事务上下文（单测直调）：同步执行，保证断言可跟随
            releases.run();
        }
    }

    private Conversation requireOwned(Long userId, Long conversationId) {
        return conversationRepository.findByIdAndUser(conversationId, userId)
                .orElseThrow(() -> new DomainException(I18N.msg(AiI18nKey.AI_CONVERSATION_FORBIDDEN)));
    }

    // ==================== 发消息（SSE 流式） ====================

    /**
     * 发送一条消息并以流式事件回调推进。事件类型见 {@link ChatStreamEvent}。
     * <p>
     * 该方法在虚拟线程里执行（SSE 请求线程），图运行是阻塞的（{@code invoke}）；
     * 片段到达时由图节点回调 onEvent。
     *
     * @param userId  登录用户 ID（Controller 线程取好传入）
     * @param request 消息入参（含可选 productId）
     * @param onEvent 事件回调（按到达顺序调用）
     */
    public void streamMessage(Long userId, ChatSendRequest request, Consumer<ChatStreamEvent> onEvent) {
        Long conversationId;
        int turnCount;
        if (request.getConversationId() == null) {
            conversationId = createConversation(userId, request.getText());
            turnCount = 0;
        } else {
            Conversation conversation = requireOwned(userId, request.getConversationId());
            conversationId = conversation.getId();
            turnCount = conversation.getTurnCount();
        }
        // 轮数上限是业务规则（状态触顶），走 AssertBusiness → HTTP 200 + 业务码；不是参数错误
        AssertBusiness.assertTrue(turnCount < turnLimit, AiI18nKey.AI_CONVERSATION_TURN_LIMIT);

        // 第一个事件先回话身份：新会话的客户端从这里拿真实 id，之后续聊都带它
        onEvent.accept(ChatStreamEvent.meta(conversationId));

        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long productId = request.getProductId();
        String userText = request.getText();

        // 先读历史再落库本条：反过来本轮提问会在历史里出现两次
        List<Message> history = historyOf(conversationId);

        // 用户消息立即落库：聊天记录是业务数据，存原文，不受「调用日志正文」开关影响
        chatMessageRepository.save(ChatMessage.userMessage(conversationId, userId, userText, productId));

        // 解析场景路由与提供商（未配置属于配置错误，没有真正发起调用，不记账）
        ChatTarget target = resolveTarget();
        AiProviderConfig primary = providerCatalog.require(target.providerCode());
        String systemPrompt = systemPrompt(productId);
        String model = StringUtils.hasText(target.model()) ? target.model() : primary.getModel();

        // 开流前插入 RUNNING 账本（正文受调用日志开关控制）
        persist(() -> callRecordRepository.save(AiCallRecord.running(requestId, userId,
                AiScene.PRODUCT_QA.getCode(), primary.getProviderCode(), CALL_TYPE_CHAT,
                model, contentOf(systemPrompt + "\n用户：" + userText), traceId)));

        AnswerTracker tracker = new AnswerTracker(onEvent);
        streamSinkRegistry.register(requestId, tracker);
        RunnableConfig runConfig = RunnableConfig.builder().threadId(GraphKeys.threadId(requestId)).build();

        try {
            Optional<OverAllState> finalState = conversationGraphFactory.graph()
                    .invoke(inputOf(requestId, target, primary, systemPrompt, model, history, userText), runConfig);

            long costTime = System.currentTimeMillis() - startTime;
            String fullAnswer = tracker.answer.toString();
            AiProviderConfig used = usedProviderOf(finalState, primary);
            int promptTokens = intOf(finalState, GraphKeys.PROMPT_TOKENS);
            int completionTokens = intOf(finalState, GraphKeys.COMPLETION_TOKENS);

            settle(requestId, AiCallRecord.STATUS_SUCCESS, used, promptTokens, completionTokens,
                    costTime, null, fullAnswer);
            saveAssistantMessage(conversationId, userId, productId, fullAnswer, promptTokens,
                    completionTokens, costTime, requestId);
            // 本次运行已正常结束，没有可恢复的断点，尽早释放检查点
            releaseCheckpoint(requestId);

            // 来源事件（首版无检索，固定空数组；阶段 B 由 RAG 填充）
            onEvent.accept(ChatStreamEvent.sources(NO_SOURCES));
            onEvent.accept(ChatStreamEvent.done(fullAnswer));
        } catch (RuntimeException e) {
            long costTime = System.currentTimeMillis() - startTime;
            String partialAnswer = tracker.answer.toString();
            String errorCode = errorCodeOf(e);
            AiProviderConfig used = primary;
            int promptTokens = 0;
            int completionTokens = 0;
            if (e instanceof AiStreamAbortedException aborted) {
                // 节点把真实用量与真实提供商（可能已降级）带出来，账本的成本口径才对得上
                used = providerOrDefault(aborted.getUsedProviderCode(), primary);
                promptTokens = aborted.getPromptTokens();
                completionTokens = aborted.getCompletionTokens();
            }

            if (tracker.firstToken) {
                // 已经吐字：用户看到了半截，按 PARTIAL 结算并保留半截回答，历史里对得上
                settle(requestId, AiCallRecord.STATUS_PARTIAL, used, promptTokens, completionTokens,
                        costTime, errorCode, partialAnswer);
                saveAssistantMessage(conversationId, userId, productId, partialAnswer, promptTokens,
                        completionTokens, costTime, requestId);
            } else {
                settle(requestId, AiCallRecord.STATUS_FAIL, used, promptTokens, completionTokens,
                        costTime, errorCode, null);
            }
            // 失败的运行保留检查点：将来接入"从断点重试"时它是唯一的现场
            // error 事件由接口层统一发出（首 token 前/后客户端都只认 event: error），这里只抛异常
            throw e;
        } finally {
            streamSinkRegistry.unregister(requestId);
        }
    }

    /**
     * 图的入参 state：一次运行的全部输入，节点只读它。
     * <p>
     * 历史是 {@link Message} 列表而不是拼好的字符串——后端不再"把聊天记录粘成一段文本"，
     * 剪裁、角色顺序、将来的工具结果都由消息结构承载。
     */
    private Map<String, Object> inputOf(String requestId, ChatTarget target, AiProviderConfig primary,
                                        String systemPrompt, String model, List<Message> history, String userText) {
        Map<String, Object> input = new HashMap<>();
        input.put(GraphKeys.INPUT, userText);
        input.put(GraphKeys.HISTORY, history);
        input.put(GraphKeys.SYSTEM, systemPrompt);
        input.put(GraphKeys.REQUEST_ID, requestId);
        input.put(GraphKeys.PRIMARY_PROVIDER, primary.getProviderCode());
        if (StringUtils.hasText(target.fallbackCode())) {
            input.put(GraphKeys.FALLBACK_PROVIDER, target.fallbackCode());
        }
        input.put(GraphKeys.MODEL, model);
        if (target.temperature() != null) {
            input.put(GraphKeys.TEMPERATURE, target.temperature());
        }
        if (target.maxTokens() != null) {
            input.put(GraphKeys.MAX_TOKENS, target.maxTokens());
        }
        return input;
    }

    /** 从库里的聊天记录还原上下文窗口（只取最近 N 条，按 id 升序） */
    private List<Message> historyOf(Long conversationId) {
        List<ChatMessage> rows = chatMessageRepository.listRecent(conversationId, contextMessages);
        List<Message> history = new ArrayList<>(rows.size());
        for (ChatMessage row : rows) {
            if (!StringUtils.hasText(row.getContent())) {
                continue;
            }
            history.add(ChatMessage.ROLE_USER.equals(row.getRole())
                    ? new UserMessage(row.getContent())
                    : new AssistantMessage(row.getContent()));
        }
        // 窗口按条数截断可能从一轮中间开始，丢掉开头的助手消息，保证上下文以用户提问起头
        int from = 0;
        while (from < history.size() && !(history.get(from) instanceof UserMessage)) {
            from++;
        }
        return from == 0 ? history : new ArrayList<>(history.subList(from, history.size()));
    }

    private void releaseCheckpoint(String requestId) {
        BaseCheckpointSaver saver = checkpointSaver.getIfAvailable();
        if (saver == null) {
            return;
        }
        try {
            saver.release(RunnableConfig.builder().threadId(GraphKeys.threadId(requestId)).build());
        } catch (Exception e) {
            // 释放失败只影响存储占用，不影响业务结果
            log.warn("释放 AI 会话检查点失败: requestId={}", requestId, e);
        }
    }

    /** 按编码取提供商配置；取不到（如降级提供商已被下线）回落到调用前的默认值 */
    private AiProviderConfig providerOrDefault(String code, AiProviderConfig fallback) {
        if (!StringUtils.hasText(code) || code.equals(fallback.getProviderCode())) {
            return fallback;
        }
        try {
            return providerCatalog.require(code);
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private AiProviderConfig usedProviderOf(Optional<OverAllState> state, AiProviderConfig fallback) {
        return state.flatMap(s -> s.value(GraphKeys.USED_PROVIDER))
                .map(Object::toString)
                .map(code -> providerOrDefault(code, fallback))
                .orElse(fallback);
    }

    private int intOf(Optional<OverAllState> state, String key) {
        return state.flatMap(s -> s.value(key))
                .filter(Number.class::isInstance)
                .map(v -> ((Number) v).intValue())
                .orElse(0);
    }

    /**
     * 本轮的系统提示：只放「怎么回答」的规则与商品锚点。
     * <p>
     * 会话历史不拼进这里——它作为 user/assistant 消息在图 state 里；
     * 阶段 B/C/D 的检索片段、工具结果、摘要同样走消息列表，不往这段字符串里堆。
     */
    private String systemPrompt(Long productId) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是商城的 AI 助理，只回答与本商城商品、平台规则、用户本人订单相关的问题。\n");
        prompt.append("不报实时价格、不承诺发货时间、不使用绝对化用语；没有依据就说没查到，不要编造。");
        if (productId != null) {
            prompt.append("\n当前用户询问的商品 ID：").append(productId)
                    .append("（只能基于该商品回答，不要切换到别的商品）");
        }
        return prompt.toString();
    }

    private ChatTarget resolveTarget() {
        AiSceneRoute sceneRoute = sceneRouteCatalog.find(AiScene.PRODUCT_QA.getCode());
        AiSceneRoute defaultRoute = sceneRouteCatalog.find(AiScene.DEFAULT.getCode());
        return SceneRoutePolicy.resolve(AiScene.PRODUCT_QA, sceneRoute, defaultRoute);
    }

    /** 助手消息落库 + 会话轮数递增 */
    private void saveAssistantMessage(Long conversationId, Long userId, Long productId, String answer,
                                      int promptTokens, int completionTokens, long costTime, String requestId) {
        chatMessageRepository.save(ChatMessage.assistantMessage(conversationId, userId, answer,
                productId, JacksonJsonUtil.toJson(NO_SOURCES), promptTokens, completionTokens,
                costTime, requestId));
        conversationRepository.touchAfterMessage(conversationId, userId);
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
        if (e instanceof AiStreamAbortedException aborted) {
            // 记底层原因（超时/断连的类型），而不是异常壳的类名
            return aborted.getCause() != null
                    ? aborted.getCause().getClass().getSimpleName()
                    : "STREAM_ABORTED";
        }
        return e instanceof DomainException domain ? domain.getCode() : e.getClass().getSimpleName();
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

    public int turnLimit() {
        return turnLimit;
    }

    /**
     * 边转发边记录：涨的是"用户已经看到的回答"。
     * <p>
     * 结算失败时用它拿半截内容，与库里的助手消息保持一致；
     * 不能从图 state 里取，异常路径上 state 不保证可读。
     */
    private static final class AnswerTracker implements Consumer<ChatStreamEvent> {

        private final Consumer<ChatStreamEvent> delegate;
        private final StringBuilder answer = new StringBuilder();
        private boolean firstToken;

        private AnswerTracker(Consumer<ChatStreamEvent> delegate) {
            this.delegate = delegate;
        }

        @Override
        public void accept(ChatStreamEvent event) {
            if (ChatStreamEvent.TYPE_DELTA.equals(event.type()) && StringUtils.hasText(event.text())) {
                firstToken = true;
                answer.append(event.text());
            }
            delegate.accept(event);
        }
    }
}