package com.youyu.ai.infrastructure.external.adapter;

import com.youyu.ai.domain.command.TextGenerateCmd;
import com.youyu.ai.domain.command.TextPolishCmd;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.service.AiTextService;
import com.youyu.ai.infrastructure.external.registry.ProviderClient;
import com.youyu.ai.infrastructure.external.registry.ProviderRegistry;
import com.youyu.ai.infrastructure.external.registry.ResolvedChatTarget;
import com.youyu.ai.infrastructure.external.registry.SceneRouter;
import com.youyu.common.exception.DomainException;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.UUID;

/**
 * AI 文本服务实现：场景路由 → 注册表取客户端 → 调用 → 记账。
 * <p>
 * 模型与密钥全部来自 DB（{@code yy_ai_provider_config} / {@code yy_ai_scene_route}），
 * 本类不再读任何 {@code application.yml} 里的 provider 配置，也不持有 Map&lt;String, ChatClient&gt;。
 * <p>
 * 场景映射：润色走 {@link AiScene#PRODUCT_DESC}（商品文案），生成走 {@link AiScene#DEFAULT}；
 * 场景未配置路由时由 DEFAULT 或注册表默认 provider 兜底。
 * <p>
 * Token 与成本：取模型返回的 {@code usage}，模型没返回就记 0，不用字符数估算伪造；
 * 记账写库失败只记日志，不允许把「账本故障」变成「用户请求失败」。
 */
@Slf4j
@Service
public class AiTextServiceImpl implements AiTextService {

    private static final String CALL_TYPE_POLISH = "polish";
    private static final String CALL_TYPE_GENERATE = "generate";

    @Resource
    private ProviderRegistry providerRegistry;

    @Resource
    private SceneRouter sceneRouter;

    @Resource
    private AiCallRecordRepository callRecordRepository;

    /** 是否记录调用正文（默认关闭，避免把用户内容落库） */
    @Value("${youyu.ai.call-log.content-enabled:false}")
    private boolean logContent;

    /** 正文落库时的截断长度 */
    @Value("${youyu.ai.call-log.content-max-length:2000}")
    private int contentMaxLength;

    @Override
    public AiTextResult polishText(TextPolishCmd command) {
        return invoke(AiScene.PRODUCT_DESC, CALL_TYPE_POLISH, buildPolishPrompt(command));
    }

    @Override
    public AiTextResult generateText(TextGenerateCmd command) {
        return invoke(AiScene.DEFAULT, CALL_TYPE_GENERATE, buildGeneratePrompt(command));
    }

    /**
     * 统一的调用路径：解析场景 → 取客户端 → 应用场景级参数覆盖 → 调用 → 记账 → 组装结果。
     */
    private AiTextResult invoke(AiScene scene, String callType, String prompt) {
        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long userId = UserContextHolder.getUserId();

        // 解析失败（未配置 / 默认不唯一）属于配置错误，没有真正发起调用，不记账
        ResolvedChatTarget target = sceneRouter.resolve(scene);
        ProviderClient providerClient = providerRegistry.client(target.providerCode());
        String model = StringUtils.hasText(target.model()) ? target.model() : providerClient.model();

        ChatClient.ChatClientRequestSpec request = providerClient.client().prompt().user(prompt);
        ChatOptions.Builder<?> options = ChatOptions.builder();
        boolean overridden = false;
        if (StringUtils.hasText(target.model())) {
            options.model(target.model());
            overridden = true;
        }
        if (target.temperature() != null) {
            options.temperature(target.temperature());
            overridden = true;
        }
        if (target.maxTokens() != null) {
            options.maxTokens(target.maxTokens());
            overridden = true;
        }
        if (overridden) {
            request = request.options(options);
        }

        log.debug("调用 AI 模型: requestId={}, provider={}, model={}, scene={}", requestId,
                providerClient.providerCode(), model, scene.getCode());

        ChatResponse response;
        try {
            response = request.call().chatResponse();
        } catch (RuntimeException e) {
            long costTime = System.currentTimeMillis() - startTime;
            persist(AiCallRecord.failure(requestId, userId, scene.getCode(), providerClient.providerCode(),
                    callType, model, errorCodeOf(e), costTime, contentOf(prompt), traceId));
            throw e;
        }

        String result = response.getResult() == null ? ""
                : response.getResult().getOutput().getText();
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        if (usage == null) {
            // 个别 OpenAI 兼容实现对非流式请求也可能不回 usage；记 0 而不是估算
            log.debug("模型未返回 usage，token 记 0: requestId={}, provider={}", requestId,
                    providerClient.providerCode());
        }
        int promptTokens = usage == null ? 0 : nullToZero(usage.getPromptTokens());
        int completionTokens = usage == null ? 0 : nullToZero(usage.getCompletionTokens());
        long costTime = System.currentTimeMillis() - startTime;

        AiCallRecord record = AiCallRecord.success(requestId, userId, scene.getCode(),
                providerClient.providerCode(), callType, model, promptTokens, completionTokens,
                providerClient.inputPricePer1k(), providerClient.outputPricePer1k(), costTime,
                contentOf(prompt), contentOf(result), traceId);
        persist(record);

        return AiTextResult.create(result, model, record.totalTokens(), costTime);
    }

    /**
     * 记账失败不影响业务：账本丢一条可以事后从日志补，用户请求失败不行。
     */
    private void persist(AiCallRecord record) {
        try {
            callRecordRepository.save(record);
        } catch (Exception e) {
            log.error("AI 调用记账失败: requestId={}, scene={}, provider={}", record.getRequestId(),
                    record.getSceneCode(), record.getProviderCode(), e);
        }
    }

    private String contentOf(String content) {
        if (!logContent || content == null) {
            return null;
        }
        return content.length() <= contentMaxLength ? content : content.substring(0, contentMaxLength);
    }

    private String errorCodeOf(RuntimeException e) {
        if (e instanceof DomainException domainException) {
            return domainException.getCode();
        }
        return e.getClass().getSimpleName();
    }

    private int nullToZero(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * 构建润色提示词
     */
    private String buildPolishPrompt(TextPolishCmd command) {
        StringBuilder prompt = new StringBuilder();

        prompt.append("请对以下文本进行润色优化。\n\n");

        if (StringUtils.hasText(command.getStyle())) {
            prompt.append("风格要求: ").append(getStyleDescription(command.getStyle())).append("\n");
        }

        if (StringUtils.hasText(command.getTargetLanguage())) {
            prompt.append("目标语言: ").append(command.getTargetLanguage()).append("\n");
        }

        if (command.getMaxLength() != null && command.getMaxLength() > 0) {
            prompt.append("长度限制: 不超过 ").append(command.getMaxLength()).append(" 字\n");
        }

        prompt.append("\n原始文本:\n").append(command.getOriginalText());
        prompt.append("\n\n请直接输出润色后的文本，不要添加任何解释。");

        return prompt.toString();
    }

    /**
     * 构建生成提示词
     */
    private String buildGeneratePrompt(TextGenerateCmd command) {
        StringBuilder prompt = new StringBuilder();

        prompt.append(command.getPrompt());

        if (StringUtils.hasText(command.getTopic())) {
            prompt.append("\n主题: ").append(command.getTopic());
        }

        if (StringUtils.hasText(command.getLength())) {
            prompt.append("\n长度要求: ").append(getLengthDescription(command.getLength()));
        }

        return prompt.toString();
    }

    /**
     * 获取风格描述
     */
    private String getStyleDescription(String style) {
        return switch (style.toLowerCase(Locale.ROOT)) {
            case "professional" -> "专业正式，适合商务场合";
            case "casual" -> "轻松随意，口语化表达";
            case "marketing" -> "营销推广风格，有吸引力";
            case "concise" -> "简洁明了，去除冗余";
            default -> "自然流畅";
        };
    }

    /**
     * 获取长度描述
     */
    private String getLengthDescription(String length) {
        return switch (length.toLowerCase(Locale.ROOT)) {
            case "short" -> "简短（100字以内）";
            case "medium" -> "中等长度（100-300字）";
            case "long" -> "详细长篇（300字以上）";
            default -> "中等长度";
        };
    }
}
