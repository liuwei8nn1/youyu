package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.SaveMerchantMenusRequest;
import com.youyu.auth.application.service.MerchantMenuApplicationService;
import com.youyu.auth.interfaces.converter.MenuConverter;
import com.youyu.auth.interfaces.vo.MenuVO;
import com.youyu.common.context.UserType;
import com.youyu.common.model.Result;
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
 * 商户功能权限（平台侧）
 * <p>
 * 平台维护「这家店能用哪些菜单」，是商户角色的上限。
 * 平台只配上限，不碰商户自己建的角色——减功能只删一行，所有角色立即生效且可恢复。
 */
@Slf4j
@Tag(name = "商户功能权限", description = "商户功能权限（平台侧）")
@RestController
@RequestMapping("/merchant-menu")
public class MerchantMenuController {

    @Resource
    private MerchantMenuApplicationService merchantMenuApplicationService;

    /**
     * 某商户当前可用的菜单ID
     */
    @Operation(summary = "某商户当前可用的菜单ID")
    @GetMapping("menus")
    @Permission(value = "platform:merchant:menu", userType = UserType.STAFF)
    public Result<List<Long>> getMerchantMenus(@RequestParam(name = "merchantId") Long merchantId) {
        return Result.success(merchantMenuApplicationService.getMerchantMenuIds(merchantId));
    }

    /**
     * 平台可配置的菜单全集（B 端 + 「平台与商户」档）
     */
    @Operation(summary = "平台可配置的菜单全集（B 端 + 「平台与商户」档）")
    @GetMapping("configurable")
    @Permission(value = "platform:merchant:menu", userType = UserType.STAFF)
    public Result<List<MenuVO>> configurable() {
        List<MenuVO> menus = merchantMenuApplicationService.listConfigurableMenus().stream()
                .map(MenuConverter.INSTANCE::toVOFlat)
                .toList();
        return Result.success(menus);
    }

    /**
     * 全量替换某商户的可用菜单
     */
    @Operation(summary = "全量替换某商户的可用菜单")
    @PostMapping("save")
    @Permission(value = "platform:merchant:menu", userType = UserType.STAFF)
    public Result<Void> save(@Valid @RequestBody SaveMerchantMenusRequest request) {
        merchantMenuApplicationService.saveMerchantMenus(request.getMerchantId(), request.getMenuIds());
        return Result.success();
    }
}
