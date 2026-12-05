package com.youyu.auth.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.UserRoleApplicationService;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 用户-角色查询接口（只读）
 * <p>
 * 分配/撤销类写操作已全部下沉到 {@code youyu-user} 的 {@code /api/user/employee} 下，
 * 由 user 服务做商户归属校验后调用 {@code /internal/auth/user-role/replace}。
 * auth 侧不再对外暴露「只凭 identityId 就能改权限」的入口，避免横向越权。
 * <p>
 * 对外入口 {@code /api/auth/user-role/**}（网关 {@code auth-staff} 路由 {@code StripPrefix=2}）。
 */
@Slf4j
@Tag(name = "用户角色查询", description = "用户-角色查询接口（只读）")
@RestController
@RequestMapping("/user-role")
public class UserRoleController {

    @Resource
    private UserRoleApplicationService userRoleApplicationService;

    @Operation(summary = "查询指定身份已分配的角色ID列表")
    @GetMapping("rolesByIdentity")
    @Permission(value = "employee:view", userType = UserType.STAFF)
    public Result<List<Long>> getUserRolesByIdentity(@RequestParam(name = "userIdentityId") Long userIdentityId) {
        return Result.success(userRoleApplicationService.getUserRoleIdsChecked(userIdentityId));
    }

    @Operation(summary = "查询拥有指定角色的身份ID列表")
    @GetMapping("usersByRole")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<List<Long>> getUsersByRole(@RequestParam(name = "roleId") Long roleId) {
        return Result.success(userRoleApplicationService.getUsersByRoleId(roleId));
    }

    @Operation(summary = "统计拥有指定角色的身份数量")
    @GetMapping("countByRole")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<Integer> countUsersByRole(@RequestParam(name = "roleId") Long roleId) {
        return Result.success(userRoleApplicationService.countUsersByRoleId(roleId));
    }

    @Operation(summary = "判断指定身份是否拥有某角色")
    @GetMapping("/hasRole")
    @Permission(Permission.LOGIN)
    public Result<Boolean> hasRole(@RequestParam(name = "userIdentityId") Long userIdentityId,
                                   @RequestParam(name = "roleId") Long roleId) {
        return Result.success(userRoleApplicationService.hasRole(userIdentityId, roleId));
    }
}
