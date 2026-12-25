package com.youyu.ai.interfaces.controller;

import com.youyu.ai.application.dto.AiProviderCreateRequest;
import com.youyu.ai.application.dto.AiProviderUpdateRequest;
import com.youyu.ai.application.service.AiConfigApplicationService;
import com.youyu.ai.interfaces.vo.AiProviderVO;
import com.youyu.ai.interfaces.vo.VendorOptionVO;
import com.youyu.ai.interfaces.vo.VendorPresetModelVO;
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
 * AI 提供商配置管理（管理端）
 * <p>
 * 每个方法都显式声明 {@code userType = UserType.STAFF}：方法级注解一旦存在，类级不参与判定，
 * 只写 {@code @Permission("ai:provider:view")} 会丢掉员工身份校验。
 * <p>
 * 密钥安全：写接口接收明文，读接口只回掩码；本类不打任何包含请求体的日志。
 */
@Slf4j
@Tag(name = "AI 提供商配置", description = "AI 模型提供商的新增、编辑、启停与连通性测试")
@RestController
@RequestMapping("/provider")
public class AiProviderController {

    @Resource
    private AiConfigApplicationService aiConfigApplicationService;

    @Operation(summary = "厂商下拉选项")
    @GetMapping("/vendors")
    @Permission(value = "ai:provider:view", userType = UserType.STAFF)
    public Result<List<VendorOptionVO>> vendorOptions() {
        return Result.success(aiConfigApplicationService.vendorOptions());
    }

    @Operation(summary = "厂商预置模型")
    @GetMapping("/preset-models")
    @Permission(value = "ai:provider:view", userType = UserType.STAFF)
    public Result<List<VendorPresetModelVO>> presetModels(@RequestParam("vendor") String vendor) {
        return Result.success(aiConfigApplicationService.presetModels(vendor));
    }

    @Operation(summary = "提供商列表")
    @GetMapping("/list")
    @Permission(value = "ai:provider:view", userType = UserType.STAFF)
    public Result<List<AiProviderVO>> listProviders() {
        return Result.success(aiConfigApplicationService.listProviders());
    }

    @Operation(summary = "提供商详情")
    @GetMapping("/detail")
    @Permission(value = "ai:provider:view", userType = UserType.STAFF)
    public Result<AiProviderVO> getProvider(@RequestParam("id") Long id) {
        return Result.success(aiConfigApplicationService.getProvider(id));
    }

    @Operation(summary = "新增提供商")
    @PostMapping("/create")
    @Permission(value = "ai:provider:create", userType = UserType.STAFF)
    public Result<Long> createProvider(@Valid @RequestBody AiProviderCreateRequest request) {
        return Result.success(aiConfigApplicationService.createProvider(request));
    }

    @Operation(summary = "编辑提供商")
    @PostMapping("/update")
    @Permission(value = "ai:provider:update", userType = UserType.STAFF)
    public Result<Void> updateProvider(@Valid @RequestBody AiProviderUpdateRequest request) {
        aiConfigApplicationService.updateProvider(request);
        return Result.success();
    }

    @Operation(summary = "删除提供商")
    @PostMapping("/delete")
    @Permission(value = "ai:provider:delete", userType = UserType.STAFF)
    public Result<Void> deleteProvider(@RequestParam("id") Long id) {
        aiConfigApplicationService.deleteProvider(id);
        return Result.success();
    }

    @Operation(summary = "设为默认提供商")
    @PostMapping("/set-default")
    @Permission(value = "ai:provider:update", userType = UserType.STAFF)
    public Result<Void> setDefault(@RequestParam("id") Long id) {
        aiConfigApplicationService.setDefault(id);
        return Result.success();
    }

    @Operation(summary = "连通性测试")
    @PostMapping("/test")
    @Permission(value = "ai:provider:test", userType = UserType.STAFF)
    public Result<AiProviderVO> testProvider(@RequestParam("id") Long id) {
        return Result.success(aiConfigApplicationService.testProvider(id));
    }
}
