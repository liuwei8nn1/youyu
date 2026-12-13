package com.youyu.ai.application.service;

import com.youyu.ai.api.dto.AiGenerateRequest;
import com.youyu.ai.api.dto.AiGenerateResponse;
import com.youyu.ai.api.dto.AiPolishRequest;
import com.youyu.ai.api.dto.AiPolishResponse;
import com.youyu.ai.domain.command.TextGenerateCmd;
import com.youyu.ai.domain.command.TextPolishCmd;
import com.youyu.ai.domain.model.AiTextResult;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AI 应用服务
 * <p>
 * 只做 api DTO ↔ 领域命令的转换，真正的用例编排在 {@link AiTextApplicationService}
 *
 */
@Slf4j
@Service
public class AiApplicationService {

    @Resource
    private AiTextApplicationService aiTextApplicationService;

    public AiPolishResponse polishText(AiPolishRequest request) {
        log.debug("执行文本润色: originalText length={}", request.getOriginalText().length());

        TextPolishCmd command = TextPolishCmd.create(
                request.getOriginalText(), request.getStyle(),
                request.getTargetLanguage(), request.getMaxLength());
        AiTextResult result = aiTextApplicationService.polishText(command);

        return AiPolishResponse.of(result.getContent(), result.getModelName(), result.getTokensUsed(),
                result.getProcessingTimeMs());
    }

    public AiGenerateResponse generateText(AiGenerateRequest request) {
        log.debug("执行文本生成: prompt length={}", request.getPrompt().length());

        TextGenerateCmd command = TextGenerateCmd.create(
                request.getPrompt(), request.getTopic(),
                request.getLength(), request.getTemperature(), request.getMaxTokens());
        AiTextResult result = aiTextApplicationService.generateText(command);

        return AiGenerateResponse.of(result.getContent(), result.getModelName(), result.getTokensUsed(),
                result.getProcessingTimeMs());
    }
}
