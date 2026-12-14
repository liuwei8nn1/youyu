package com.youyu.ai.interfaces.controller;

import com.youyu.ai.api.dto.AiGenerateRequest;
import com.youyu.ai.api.dto.AiGenerateResponse;
import com.youyu.ai.api.dto.AiPolishRequest;
import com.youyu.ai.api.dto.AiPolishResponse;
import com.youyu.ai.application.service.AiTextApplicationService;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.common.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 一次性文本接口（外部）：润色 / 生成。
 * <p>
 * 网关 {@code Path=/api/ai/**} + LOGIN + {@code StripPrefix=2}，H5 直接调用，不再走 Feign。
 * 一次调用只回一段文本，不涉及会话上下文与工具；多轮问答在 {@link AiChatController}。
 * <p>
 * 入参 / 出参直接复用 api 模块的 {@code AiPolishRequest} / {@code AiPolishResponse} 等
 * 契约类：外部 REST 与未来跨服务 Feign 用同一份 DTO，不各写一套。
 * <p>
 * <b>不挂 {@code @Permission}</b>：生成结果只是预览，写回仍由商品的保存接口鉴权，
 * 避免 AI 服务反过来依赖商品域的权限码。
 * <p>
 * 入参是信任边界：{@code @Valid} 触发 {@code @CheckForm} 校验，Service 不重复判空。
 */
@Slf4j
@Tag(name = "AI 文本处理", description = "商品文案润色与文本生成")
@RestController
@RequestMapping("/text")
public class AiTextController {

    @Resource
    private AiTextApplicationService aiTextApplicationService;

    @Operation(summary = "文本润色")
    @PostMapping("/polish")
    public Result<AiPolishResponse> polish(@Valid @RequestBody AiPolishRequest request) {
        log.debug("执行文本润色: originalText length={}", request.getOriginalText().length());
        AiTextResult result = aiTextApplicationService.polishText(request);
        return Result.success(AiPolishResponse.of(result.getContent(), result.getModelName(),
                result.getTokensUsed(), result.getProcessingTimeMs()));
    }

    @Operation(summary = "文本生成")
    @PostMapping("/generate")
    public Result<AiGenerateResponse> generate(@Valid @RequestBody AiGenerateRequest request) {
        log.debug("执行文本生成: prompt length={}", request.getPrompt().length());
        AiTextResult result = aiTextApplicationService.generateText(request);
        return Result.success(AiGenerateResponse.of(result.getContent(), result.getModelName(),
                result.getTokensUsed(), result.getProcessingTimeMs()));
    }
}
