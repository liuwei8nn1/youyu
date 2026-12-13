package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.AiSceneRouteSaveRequest;
import com.youyu.ai.application.service.AiConfigApplicationService;
import com.youyu.ai.interfaces.vo.AiSceneRouteVO;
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
 * AI 场景路由管理（管理端）
 * <p>
 * 一个场景最多一条路由，没配的场景由上层的 DEFAULT / 注册表默认 provider 兜底，
 * 所以这里的「新增」是可选动作，不是必填项。
 */
@Slf4j
@Tag(name = "AI 场景路由", description = "业务场景用哪个提供商、要不要覆盖模型参数")
@RestController
@RequestMapping("/scene-route")
public class AiSceneRouteController {

    @Resource
    private AiConfigApplicationService aiConfigApplicationService;

    @Operation(summary = "路由列表")
    @GetMapping("/list")
    @Permission(value = "ai:route:view", userType = UserType.STAFF)
    public Result<List<AiSceneRouteVO>> listRoutes() {
        return Result.success(aiConfigApplicationService.listRoutes());
    }

    @Operation(summary = "可选场景（下拉）")
    @GetMapping("/scenes")
    @Permission(value = "ai:route:view", userType = UserType.STAFF)
    public Result<List<Map<String, String>>> sceneOptions() {
        return Result.success(aiConfigApplicationService.sceneOptions());
    }

    @Operation(summary = "保存路由（id 为空即新增）")
    @PostMapping("/save")
    @Permission(value = "ai:route:update", userType = UserType.STAFF)
    public Result<Long> saveRoute(@Valid @RequestBody AiSceneRouteSaveRequest request) {
        return Result.success(aiConfigApplicationService.saveRoute(request));
    }

    @Operation(summary = "删除路由")
    @PostMapping("/delete")
    @Permission(value = "ai:route:delete", userType = UserType.STAFF)
    public Result<Void> deleteRoute(@RequestParam("id") Long id) {
        aiConfigApplicationService.deleteRoute(id);
        return Result.success();
    }
}
