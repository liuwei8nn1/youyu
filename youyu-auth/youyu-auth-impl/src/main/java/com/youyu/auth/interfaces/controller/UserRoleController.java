package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.AssignRoleRequest;
import com.youyu.auth.application.dto.AssignRolesRequest;
import com.youyu.auth.application.dto.RevokeRoleRequest;
import com.youyu.auth.application.service.UserRoleApplicationService;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.common.model.Result;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户-角色分配接口（对外，仅 B 端员工）
 * <p>
 * 短路径 {@code /user-role}，对外入口 {@code /api/auth/user-role/**}
 * （网关 {@code auth-staff} 路由 {@code StripPrefix=2} + {@code requiredUserType: STAFF}）。
 */
@Slf4j
@RestController
@RequestMapping("/user-role")
public class UserRoleController {

    @Resource
    private UserRoleApplicationService userRoleApplicationService;
    @Resource
    private UserIdentityRepository userIdentityRepository;

    @PostMapping("/assign")
    @Permission("user:update")
    public Result<Void> assignRole(@Valid @RequestBody AssignRoleRequest request) {
        Long userIdentityId = request.getUserIdentityId();
        if (userIdentityId == null) {
            userIdentityId = getUserIdentityId(request.getUserId(), request.getUserType());
        }

        userRoleApplicationService.assignRoleToUser(
                userIdentityId,
                request.getUserId(),
                request.getUserType(),
                request.getRoleId()
        );
        return Result.success();
    }

    @PostMapping("/assignRoles")
    @Permission("user:update")
    public Result<Void> assignRoles(@Valid @RequestBody AssignRolesRequest request) {
        Long userIdentityId = request.getUserIdentityId();
        if (userIdentityId == null) {
            userIdentityId = getUserIdentityId(request.getUserId(), request.getUserType());
        }

        userRoleApplicationService.assignRolesToUser(
                userIdentityId,
                request.getUserId(),
                request.getUserType(),
                request.getRoleIds()
        );
        return Result.success();
    }

    @PostMapping("/revoke")
    @Permission("user:update")
    public Result<Void> revokeRole(@Valid @RequestBody RevokeRoleRequest request) {
        userRoleApplicationService.revokeRoleFromUser(
                request.getUserIdentityId(),
                request.getRoleId()
        );
        return Result.success();
    }

    @PostMapping("/revokeAll")
    @Permission("user:update")
    public Result<Void> revokeAllRoles(@RequestParam(name = "userIdentityId") Long userIdentityId) {
        userRoleApplicationService.revokeAllRolesFromUser(userIdentityId);
        return Result.success();
    }

    @GetMapping("/roles/byIdentity")
    @Permission(Permission.LOGIN)
    public Result<List<Long>> getUserRolesByIdentity(@RequestParam(name = "userIdentityId") Long userIdentityId) {
        List<Long> roleIds = userRoleApplicationService.getUserRoleIds(userIdentityId);
        return Result.success(roleIds);
    }

    @GetMapping("/roles/byUser")
    @Permission(Permission.LOGIN)
    public Result<List<Long>> getUserRolesByUser(@RequestParam(name = "userId") Long userId,
                                                 @RequestParam(name = "userType") Integer userType) {
        List<Long> roleIds = userRoleApplicationService.getUserRoleIdsByUserIdAndType(userId, userType);
        return Result.success(roleIds);
    }

    @GetMapping("/users/byRole")
    @Permission("role:view")
    public Result<List<Long>> getUsersByRole(@RequestParam(name = "roleId") Long roleId) {
        List<Long> userIdentityIds = userRoleApplicationService.getUsersByRoleId(roleId);
        return Result.success(userIdentityIds);
    }

    @GetMapping("/count/byRole")
    @Permission("role:view")
    public Result<Integer> countUsersByRole(@RequestParam(name = "roleId") Long roleId) {
        int count = userRoleApplicationService.countUsersByRoleId(roleId);
        return Result.success(count);
    }

    @GetMapping("/hasRole")
    @Permission(Permission.LOGIN)
    public Result<Boolean> hasRole(@RequestParam(name = "userIdentityId") Long userIdentityId,
                                   @RequestParam(name = "roleId") Long roleId) {
        boolean hasRole = userRoleApplicationService.hasRole(userIdentityId, roleId);
        return Result.success(hasRole);
    }

    private Long getUserIdentityId(Long userId, Integer userType) {
        return userIdentityRepository.findByUserIdAndType(userId, userType)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在: userId=" + userId + ", userType=" + userType))
                .getId();
    }
}