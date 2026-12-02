package com.youyu.ai.domain.service;

import com.youyu.ai.domain.model.AiTextResult;
import com.youyu.ai.domain.command.TextGenerateCommand;
import com.youyu.ai.domain.command.TextPolishCommand;

/**
 * AI 文本服务端口（领域层定义）
 * <p>
 * 实现位于 infrastructure/external/adapter（Spring AI 多模型接入）
 *
 */
public interface AiTextService {

    /**
     * 文本润色
     *
     * @param command 润色指令
     * @return 润色结果
     */
    AiTextResult polishText(TextPolishCommand command);

    /**
     * 文本生成
     *
     * @param command 生成指令
     * @return 生成结果
     */
    AiTextResult generateText(TextGenerateCommand command);
}
