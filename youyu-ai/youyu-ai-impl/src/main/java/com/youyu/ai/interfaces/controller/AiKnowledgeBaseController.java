package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.KnowledgeBaseRequest;
import com.youyu.ai.application.service.AiKnowledgeBaseApplicationService;
import com.youyu.ai.interfaces.vo.KnowledgeBaseVO;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * AI 知识库管理（管理端）：知识库 CRUD 与简单用户可见性授权。
 */
@Tag(name = "AI 知识库分组管理", description = "知识库的创建、编辑、删除与可见用户配置")
@RestController
@RequestMapping("/knowledge/base")
public class AiKnowledgeBaseController {

    @Resource
    private AiKnowledgeBaseApplicationService knowledgeBaseApplicationService;

    @Operation(summary = "知识库列表")
    @GetMapping("/list")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<List<KnowledgeBaseVO>> list() {
        return Result.success(knowledgeBaseApplicationService.list());
    }

    @Operation(summary = "创建知识库")
    @PostMapping("/create")
    @Permission(value = "ai:knowledge:create", userType = UserType.STAFF)
    public Result<Map<String, Long>> create(@Valid @RequestBody KnowledgeBaseRequest request) {
        return Result.success(Map.of("id", knowledgeBaseApplicationService.create(request)));
    }

    @Operation(summary = "修改知识库")
    @PostMapping("/update")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Void> update(@Valid @RequestBody KnowledgeBaseRequest request) {
        knowledgeBaseApplicationService.update(request);
        return Result.success();
    }

    @Operation(summary = "删除知识库")
    @PostMapping("/delete")
    @Permission(value = "ai:knowledge:delete", userType = UserType.STAFF)
    public Result<Void> delete(@RequestParam("id") Long id) {
        knowledgeBaseApplicationService.delete(id);
        return Result.success();
    }
}