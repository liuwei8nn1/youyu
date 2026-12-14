package com.youyu.ai.application.service;

import com.youyu.ai.api.dto.AiGenerateRequest;
import com.youyu.ai.api.dto.AiPolishRequest;
import com.youyu.ai.domain.model.AiCallRecord;
import com.youyu.ai.domain.model.AiProviderConfig;
import com.youyu.ai.domain.model.AiScene;
import com.youyu.ai.domain.model.AiSceneRoute;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.ChatTarget;
import com.youyu.ai.domain.repository.AiCallRecordRepository;
import com.youyu.ai.domain.service.ProviderCatalog;
import com.youyu.ai.domain.service.SceneRouteCatalog;
import com.youyu.ai.domain.service.SceneRoutePolicy;
import com.youyu.ai.infrastructure.external.adapter.chat.AiChatClientRegistry;
import com.youyu.common.exception.DomainException;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.UUID;

/**
 * 一次性文本用例编排（应用层）：解析场景 → 取提供商 → 调模型 → 记账。
 * <p>
 * 这是「一问一答、无状态」的链路：不注入会话上下文、不挂工具，也不需要 agent 循环。
 * 润色走 {@link AiScene#PRODUCT_DESC}（商品文案），生成走 {@link AiScene#DEFAULT}；
 * 场景未配置路由时按 {@link SceneRoutePolicy} 回落到 DEFAULT 或默认提供商。
 * <p>
 * 记账写库失败只记日志，不允许把「账本故障」变成「用户请求失败」。
 */
@Slf4j
@Service
public class AiTextApplicationService {

    private static final String CALL_TYPE_POLISH = "polish";
    private static final String CALL_TYPE_GENERATE = "generate";

    @Resource
    private ProviderCatalog providerCatalog;

    @Resource
    private SceneRouteCatalog sceneRouteCatalog;

    @Resource
    private AiChatClientRegistry chatClientRegistry;

    @Resource
    private AiCallRecordRepository callRecordRepository;

    /** 是否记录调用正文（默认关闭，避免把用户内容落库） */
    @Value("${youyu.ai.call-log.content-enabled:false}")
    private boolean logContent;

    /** 正文落库时的截断长度 */
    @Value("${youyu.ai.call-log.content-max-length:2000}")
    private int contentMaxLength;

    public AiTextResult polishText(AiPolishRequest request) {
        return invoke(AiScene.PRODUCT_DESC, CALL_TYPE_POLISH, buildPolishPrompt(request), null, null);
    }

    public AiTextResult generateText(AiGenerateRequest request) {
        return invoke(AiScene.DEFAULT, CALL_TYPE_GENERATE, buildGeneratePrompt(request),
                request.getTemperature(), request.getMaxTokens());
    }

    /**
     * 统一调用路径：请求级参数（温度 / 最大 token）优先，其次场景路由，最后提供商默认。
     */
    private AiTextResult invoke(AiScene scene, String callType, String prompt, Double temperature,
                                Integer maxTokens) {
        long startTime = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString().replace("-", "");
        String traceId = MDC.get(TraceIdGenerator.TRACE_ID);
        Long userId = UserContextHolder.getUserId();

        // 解析失败（未配置 / 默认不唯一）属于配置错误，没有真正发起调用，不记账
        AiSceneRoute sceneRoute = sceneRouteCatalog.find(scene.getCode());
        AiSceneRoute defaultRoute = scene == AiScene.DEFAULT ? null
                : sceneRouteCatalog.find(AiScene.DEFAULT.getCode());
        ChatTarget target = SceneRoutePolicy.resolve(scene, sceneRoute, defaultRoute);
        AiProviderConfig config = providerCatalog.require(target.providerCode());
        String model = StringUtils.hasText(target.model()) ? target.model() : config.getModel();

        ChatOptions.Builder<?> options = ChatOptions.builder().model(model);
        Double actualTemperature = temperature != null ? temperature : target.temperature();
        Integer actualMaxTokens = maxTokens != null ? maxTokens : target.maxTokens();
        if (actualTemperature != null) {
            options.temperature(actualTemperature);
        }
        if (actualMaxTokens != null) {
            options.maxTokens(actualMaxTokens);
        }

        log.debug("调用 AI 模型: requestId={}, provider={}, model={}, scene={}", requestId,
                config.getProviderCode(), model, scene.getCode());

        ChatResponse response;
        try {
            response = chatClientRegistry.clientOf(config).prompt()
                    .user(prompt)
                    .options(options)
                    .call()
                    .chatResponse();
        } catch (RuntimeException e) {
            long costTime = System.currentTimeMillis() - startTime;
            persist(AiCallRecord.failure(requestId, userId, scene.getCode(), config.getProviderCode(),
                    callType, model, errorCodeOf(e), costTime, contentOf(prompt), traceId));
            throw e;
        }

        long costTime = System.currentTimeMillis() - startTime;
        String content = textOf(response);
        Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
        int promptTokens = usage == null || usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
        int completionTokens = usage == null || usage.getCompletionTokens() == null ? 0
                : usage.getCompletionTokens();
        if (usage == null) {
            // 个别 OpenAI 兼容实现对非流式请求也可能不回 usage；记 0 而不是估算
            log.debug("模型未返回 usage，token 记 0: model={}", model);
        }

        AiCallRecord record = AiCallRecord.success(requestId, userId, scene.getCode(),
                config.getProviderCode(), callType, model, promptTokens, completionTokens,
                config.getInputPricePer1k(), config.getOutputPricePer1k(),
                costTime, contentOf(prompt), contentOf(content), traceId);
        persist(record);

        return AiTextResult.create(content, model, record.totalTokens(), costTime);
    }

    private String textOf(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String text = response.getResult().getOutput().getText();
        return text == null ? "" : text;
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

    /**
     * 构建润色提示词
     */
    private String buildPolishPrompt(AiPolishRequest request) {
        StringBuilder prompt = new StringBuilder();

        prompt.append("请对以下文本进行润色优化。\n\n");

        if (StringUtils.hasText(request.getStyle())) {
            prompt.append("风格要求: ").append(getStyleDescription(request.getStyle())).append("\n");
        }

        if (StringUtils.hasText(request.getTargetLanguage())) {
            prompt.append("目标语言: ").append(request.getTargetLanguage()).append("\n");
        }

        // 用户用自己的话补的润色方向（可选）：原样透传给模型，不翻译不加工
        if (StringUtils.hasText(request.getHint())) {
            prompt.append("润色要求: ").append(request.getHint().trim()).append("\n");
        }

        if (request.getMaxLength() != null && request.getMaxLength() > 0) {
            prompt.append("长度限制: 不超过 ").append(request.getMaxLength()).append(" 字\n");
        }

        prompt.append("\n原始文本:\n").append(request.getOriginalText());
        prompt.append("\n\n请直接输出润色后的文本，不要添加任何解释。");

        return prompt.toString();
    }

    /**
     * 构建生成提示词
     */
    private String buildGeneratePrompt(AiGenerateRequest request) {
        StringBuilder prompt = new StringBuilder();

        prompt.append(request.getPrompt());

        if (StringUtils.hasText(request.getTopic())) {
            prompt.append("\n主题: ").append(request.getTopic());
        }

        if (StringUtils.hasText(request.getLength())) {
            prompt.append("\n长度要求: ").append(getLengthDescription(request.getLength()));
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
