package com.youyu.ai.application.service;

import com.youyu.ai.api.dto.*;
import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.model.TextGenerateCommand;
import com.youyu.ai.domain.model.TextPolishCommand;
import com.youyu.ai.domain.service.AiTextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * AI 应用服务
 * <p>
 * 负责 api DTO ↔ 领域模型转换，编排领域端口调用
 *
 * @author YouYu Team
 * @since 2026/05/07
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiApplicationService {

    private final AiTextService aiTextService;

    public AiPolishResponse polishText(AiPolishRequest request) {
        log.debug("执行文本润色: originalText length={}",
            request.getOriginalText() != null ? request.getOriginalText().length() : 0);

        TextPolishCommand command = TextPolishCommand.create(
            request.getOriginalText(), request.getStyle(),
            request.getTargetLanguage(), request.getMaxLength());
        AiTextResult result = aiTextService.polishText(command);

        return AiPolishResponse.builder()
            .polishedText(result.getContent())
            .modelName(result.getModelName())
            .tokensUsed(result.getTokensUsed())
            .processingTimeMs(result.getProcessingTimeMs())
            .build();
    }

    public AiGenerateResponse generateText(AiGenerateRequest request) {
        log.debug("执行文本生成: prompt length={}",
            request.getPrompt() != null ? request.getPrompt().length() : 0);

        TextGenerateCommand command = TextGenerateCommand.create(
            request.getPrompt(), request.getTopic(),
            request.getLength(), request.getTemperature(), request.getMaxTokens());
        AiTextResult result = aiTextService.generateText(command);

        return AiGenerateResponse.builder()
            .generatedText(result.getContent())
            .modelName(result.getModelName())
            .tokensUsed(result.getTokensUsed())
            .processingTimeMs(result.getProcessingTimeMs())
            .build();
    }
}
