package com.youyu.auth.interfaces.controller.internal;

import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.auth.api.dto.InitializeMerchantRolesRequest;
import com.youyu.auth.application.service.RoleApplicationService;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 角色内部接口（服务间调用专用）
 * <p>
 * 外部不可达：路径在 {@code /internal/auth/**} 下，网关 {@code NotInternal=} 谓词 +
 * {@code InternalPathBlockFilter} 双重兜底。
 * <p>
 * 不加 {@code @Permission}：Feign 调用不带登录上下文，加了必然 403（见《安全规范》）。
 */
@Slf4j
@RestController
@RequestMapping("/internal/auth/role")
public class AuthRoleInternalController implements AuthRoleFeignClient {

    @Resource
    private RoleApplicationService roleApplicationService;

    @Override
    @GetMapping("/idByCode")
    public Result<Long> getRoleIdByCode(@RequestParam("merchantId") Long merchantId,
                                        @RequestParam("roleCode") String roleCode) {
        Long roleId = roleApplicationService.findRoleIdByCode(merchantId, roleCode);
        if (roleId == null) {
            log.warn("内部查询角色ID未命中，merchantId: {}, roleCode: {}", merchantId, roleCode);
        }
        return Result.success(roleId);
    }

    @Override
    @PostMapping("/initializeMerchantRoles")
    public Result<Long> initializeMerchantRoles(@RequestBody InitializeMerchantRolesRequest request) {
        log.info("初始化商户角色，merchantId: {}, ownerIdentityId: {}",
                request.getMerchantId(), request.getOwnerIdentityId());
        return Result.success(roleApplicationService.initializeMerchantRoles(
                request.getMerchantId(), request.getOwnerIdentityId()));
    }

    @Override
    @PostMapping("/deleteMerchantRoles")
    public Result<Void> deleteMerchantRoles(@RequestParam("merchantId") Long merchantId) {
        roleApplicationService.deleteMerchantRoles(merchantId);
        return Result.success();
    }
}
