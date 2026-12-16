package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.AiModelSaveRequest;
import com.youyu.ai.application.service.AiConfigApplicationService;
import com.youyu.ai.interfaces.vo.AiModelVO;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * AI 模型配置管理（管理端）：模型级上下文与摘要策略。
 * <p>
 * 复用提供商的权限码（ai:provider:*），管理页与提供商配置在同一入口下维护。
 */
@Slf4j
@Tag(name = "AI 模型配置", description = "模型级上下文窗口、摘要压缩策略的新增、编辑与启停")
@RestController
@RequestMapping("/model")
public class AiModelController {

    @Resource
    private AiConfigApplicationService aiConfigApplicationService;

    @Operation(summary = "模型列表")
    @GetMapping("/list")
    @Permission(value = "ai:provider:view", userType = UserType.STAFF)
    public Result<List<AiModelVO>> listModels() {
        return Result.success(aiConfigApplicationService.listModels());
    }

    @Operation(summary = "新增模型")
    @PostMapping("/create")
    @Permission(value = "ai:provider:create", userType = UserType.STAFF)
    public Result<Long> createModel(@Valid @RequestBody AiModelSaveRequest request) {
        return Result.success(aiConfigApplicationService.createModel(request));
    }

    @Operation(summary = "编辑模型")
    @PostMapping("/update")
    @Permission(value = "ai:provider:update", userType = UserType.STAFF)
    public Result<Void> updateModel(@Valid @RequestBody AiModelSaveRequest request) {
        aiConfigApplicationService.updateModel(request);
        return Result.success();
    }

    @Operation(summary = "删除模型")
    @PostMapping("/delete")
    @Permission(value = "ai:provider:delete", userType = UserType.STAFF)
    public Result<Void> deleteModel(@RequestParam("id") Long id) {
        aiConfigApplicationService.deleteModel(id);
        return Result.success();
    }
}