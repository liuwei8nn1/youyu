package com.youyu.ai.interfaces.controller.internal;

import com.youyu.ai.api.client.AiFeignClient;
import com.youyu.ai.api.dto.AiGenerateRequest;
import com.youyu.ai.api.dto.AiGenerateResponse;
import com.youyu.ai.api.dto.AiPolishRequest;
import com.youyu.ai.api.dto.AiPolishResponse;
import com.youyu.ai.application.service.AiApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 服务 Controller
 * <p>
 * <b>不要加 {@code @Permission}</b>：整类是 {@code AiFeignClient} 的 Feign 入口，
 * 由 {@code youyu-ai-sdk} 在服务间调用，没有登录上下文。
 * <p>
 * 入参是信任边界：{@code @Valid} 触发 {@code @CheckForm} 校验，校验失败由
 * {@code GlobalExceptionHandler} 统一转成业务错误，Service 层不重复判空。
 */
@Slf4j
@RestController
@RequestMapping("/internal/ai")
public class InternalAiController implements AiFeignClient {

    @Resource
    private AiApplicationService aiApplicationService;

    /**
     * 文本润色
     *
     * @param request 润色请求
     * @return 润色结果
     */
    @PostMapping("/polish")
    public Result<AiPolishResponse> polishText(@Valid @RequestBody AiPolishRequest request) {
        AiPolishResponse response = aiApplicationService.polishText(request);
        return Result.success(response);
    }

    /**
     * 文本生成
     *
     * @param request 生成请求
     * @return 生成结果
     */
    @PostMapping("/generate")
    public Result<AiGenerateResponse> generateText(@Valid @RequestBody AiGenerateRequest request) {
        AiGenerateResponse response = aiApplicationService.generateText(request);
        return Result.success(response);
    }
}
