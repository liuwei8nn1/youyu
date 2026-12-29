package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.KnowledgeChunkConfigRequest;
import com.youyu.ai.application.dto.KnowledgeDebugRequest;
import com.youyu.ai.application.dto.KnowledgeReembedRequest;
import com.youyu.ai.application.dto.KnowledgeUploadRequest;
import com.youyu.ai.application.service.AiKnowledgeApplicationService;
import com.youyu.ai.interfaces.vo.KnowledgeDebugVO;
import com.youyu.ai.interfaces.vo.KnowledgeDetailVO;
import com.youyu.ai.interfaces.vo.KnowledgeDocVO;
import com.youyu.ai.interfaces.vo.KnowledgeUploadVO;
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
import java.util.Map;

/**
 * 知识库管理（管理端）：资料上传登记、列表 / 详情、重新处理 / 重解析、修改切块参数、停止处理、重新向量化、删除与检索调试台。
 * <p>
 * 网关 {@code /api/ai/knowledge/**} StripPrefix=2；每个方法显式声明 {@code userType = UserType.STAFF}。
 * 调试接口复用 {@code ai:knowledge:view}（只读），不单开权限码。
 */
@Slf4j
@Tag(name = "AI 知识库管理", description = "平台政策资料的上传登记、切片预览、重新处理与检索调试")
@RestController
@RequestMapping("/knowledge")
public class AiKnowledgeController {

    @Resource
    private AiKnowledgeApplicationService knowledgeApplicationService;

    @Operation(summary = "上传登记资料")
    @PostMapping("/upload")
    @Permission(value = "ai:knowledge:create", userType = UserType.STAFF)
    public Result<KnowledgeUploadVO> upload(@Valid @RequestBody KnowledgeUploadRequest request) {
        return Result.success(knowledgeApplicationService.upload(request));
    }

    @Operation(summary = "资料列表")
    @GetMapping("/list")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<List<KnowledgeDocVO>> list(@RequestParam(value = "kbId", required = false) Long kbId) {
        return Result.success(knowledgeApplicationService.list(kbId));
    }

    @Operation(summary = "资料详情")
    @GetMapping("/detail")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<KnowledgeDetailVO> detail(@RequestParam("id") Long id,
                                            @RequestParam(value = "page", required = false) Integer page,
                                            @RequestParam(value = "size", required = false) Integer size) {
        return Result.success(knowledgeApplicationService.detail(id, page, size));
    }

    @Operation(summary = "重新处理")
    @PostMapping("/reprocess")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Map<String, String>> reprocess(@RequestParam("id") Long id) {
        return Result.success(Map.of("status", knowledgeApplicationService.reprocess(id)));
    }

    @Operation(summary = "重解析")
    @PostMapping("/reparse")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Map<String, String>> reparse(@RequestParam("id") Long id) {
        return Result.success(Map.of("status", knowledgeApplicationService.reparse(id)));
    }

    @Operation(summary = "修改切块参数并重新切块")
    @PostMapping("/chunk-config")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Map<String, String>> updateChunkConfig(@Valid @RequestBody KnowledgeChunkConfigRequest request) {
        return Result.success(Map.of("status", knowledgeApplicationService.updateChunkConfig(request)));
    }

    @Operation(summary = "停止处理")
    @PostMapping("/stop")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Map<String, String>> stop(@RequestParam("id") Long id) {
        return Result.success(Map.of("status", knowledgeApplicationService.stop(id)));
    }

    @Operation(summary = "重新向量化")
    @PostMapping("/reembed")
    @Permission(value = "ai:knowledge:update", userType = UserType.STAFF)
    public Result<Map<String, Integer>> reembed(@RequestBody(required = false) KnowledgeReembedRequest request) {
        return Result.success(Map.of("queued", knowledgeApplicationService.reembed(request)));
    }

    @Operation(summary = "删除资料")
    @PostMapping("/delete")
    @Permission(value = "ai:knowledge:delete", userType = UserType.STAFF)
    public Result<Void> delete(@RequestParam("id") Long id) {
        knowledgeApplicationService.delete(id);
        return Result.success();
    }

    @Operation(summary = "检索调试")
    @PostMapping("/debug")
    @Permission(value = "ai:knowledge:view", userType = UserType.STAFF)
    public Result<KnowledgeDebugVO> debug(@Valid @RequestBody KnowledgeDebugRequest request) {
        return Result.success(knowledgeApplicationService.debug(request));
    }
}