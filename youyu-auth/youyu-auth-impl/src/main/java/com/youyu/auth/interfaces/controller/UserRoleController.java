package com.youyu.auth.interfaces.controller;

import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.UserRoleApplicationService;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.common.model.Result;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 用户-角色管理控制器（Auth 领域）
 * <p>
 * 职责：管理用户与角色的授权关系
 */
@Slf4j
@RestController
/**
 * 用户-角色分配接口（对外，仅 B 端员工）
 * <p>
 * 路径为短路径 {@code /user-role}，对外入口是 {@code /api/auth/user-role/**}
 * （网关 {@code auth-staff} 路由 {@code StripPrefix=2} + {@code requiredUserType: STAFF}）。
 * <p>
 * 原为 {@code /api/auth/user-role}，与网关规则冲突：网关已剥掉 {@code /api/auth}，
 * 下游收到的是 {@code /user-role/assign}，与原类路径重复，实际 404。
 */
@RequestMapping("/user-role")
@RequiredArgsConstructor
public class UserRoleController {

    private final UserRoleApplicationService userRoleApplicationService;
    private final UserIdentityRepository userIdentityRepository;  // 新增：查询用户身份

    /**
     * 为用户分配单个角色
     *
     * @param request 分配请求
     * @return 操作结果
     */
    @PostMapping("/assign")
    @Permission("user:update")
    public Result<Void> assignRole(@RequestBody AssignRoleRequest request) {
        userRoleApplicationService.assignRoleToUser(
                request.getUserIdentityId(),
                request.getUserId(),
                request.getUserType(),
                request.getRoleId()
        );
        return Result.success();
    }

    /**
     * 为用户批量分配角色
     *
     * @param request 批量分配请求
     * @return 操作结果
     */
    @PostMapping("/assignBatch")
    @Permission("user:update")
    public Result<Void> assignRoles(@RequestBody AssignRolesRequest request) {
        // 如果没有提供 userIdentityId，则根据 userId + userType 查询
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

    /**
     * 撤销用户的指定角色
     *
     * @param request 撤销请求
     * @return 操作结果
     */
    @PostMapping("/revoke")
    @Permission("user:update")
    public Result<Void> revokeRole(@RequestBody RevokeRoleRequest request) {
        userRoleApplicationService.revokeRoleFromUser(
                request.getUserIdentityId(),
                request.getRoleId()
        );
        return Result.success();
    }

    /**
     * 撤销用户的所有角色
     *
     * @param userIdentityId 用户身份ID
     * @return 操作结果
     */
    @PostMapping("/revokeAll")
    @Permission("user:update")
    public Result<Void> revokeAllRoles(@RequestParam Long userIdentityId) {
        userRoleApplicationService.revokeAllRolesFromUser(userIdentityId);
        return Result.success();
    }

    /**
     * 查询用户的角色ID列表（通过 userIdentityId）
     *
     * @param userIdentityId 用户身份ID
     * @return 角色ID列表
     */
    @GetMapping("/roles/byIdentity")
    @Permission(Permission.LOGIN)
    public Result<List<Long>> getUserRolesByIdentity(@RequestParam Long userIdentityId) {
        List<Long> roleIds = userRoleApplicationService.getUserRoleIds(userIdentityId);
        return Result.success(roleIds);
    }

    /**
     * 查询用户的角色ID列表（通过 userId + userType）
     *
     * @param userId   用户业务ID
     * @param userType 用户类型
     * @return 角色ID列表
     */
    @GetMapping("/roles/byUser")
    @Permission(Permission.LOGIN)
    public Result<List<Long>> getUserRolesByUser(
            @RequestParam Long userId,
            @RequestParam Integer userType
    ) {
        List<Long> roleIds = userRoleApplicationService.getUserRoleIdsByUserIdAndType(userId, userType);
        return Result.success(roleIds);
    }

    /**
     * 查询拥有指定角色的用户列表
     *
     * @param roleId 角色ID
     * @return 用户身份ID列表
     */
    @GetMapping("/users/byRole")
    @Permission("role:view")
    public Result<List<Long>> getUsersByRole(@RequestParam Long roleId) {
        List<Long> userIdentityIds = userRoleApplicationService.getUsersByRoleId(roleId);
        return Result.success(userIdentityIds);
    }

    /**
     * 统计角色的用户数量
     *
     * @param roleId 角色ID
     * @return 用户数量
     */
    @GetMapping("/count/byRole")
    @Permission("role:view")
    public Result<Integer> countUsersByRole(@RequestParam Long roleId) {
        int count = userRoleApplicationService.countUsersByRoleId(roleId);
        return Result.success(count);
    }

    /**
     * 检查用户是否拥有指定角色
     *
     * @param userIdentityId 用户身份ID
     * @param roleId         角色ID
     * @return true-拥有，false-不拥有
     */
    @GetMapping("/hasRole")
    @Permission(Permission.LOGIN)
    public Result<Boolean> hasRole(
            @RequestParam Long userIdentityId,
            @RequestParam Long roleId
    ) {
        boolean hasRole = userRoleApplicationService.hasRole(userIdentityId, roleId);
        return Result.success(hasRole);
    }

    /**
     * 根据 userId + userType 获取 userIdentityId
     */
    private Long getUserIdentityId(Long userId, Integer userType) {
        return userIdentityRepository.findByUserIdAndType(userId, userType)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在: userId=" + userId + ", userType=" + userType))
                .getId();
    }

    // ==================== DTO类 ====================

    /**
     * 分配单个角色请求
     */
    @Data
    public static class AssignRoleRequest {
        /**
         * 用户身份ID (yy_user_identity.id)
         */
        private Long userIdentityId;

        /**
         * 用户业务ID
         */
        private Long userId;

        /**
         * 用户类型
         */
        private Integer userType;

        /**
         * 角色ID
         */
        private Long roleId;
    }

    /**
     * 批量分配角色请求
     */
    @Data
    public static class AssignRolesRequest {
        /**
         * 用户身份ID (yy_user_identity.id)
         */
        private Long userIdentityId;

        /**
         * 用户业务ID
         */
        private Long userId;

        /**
         * 用户类型
         */
        private Integer userType;

        /**
         * 角色ID列表
         */
        private List<Long> roleIds;
    }

    /**
     * 撤销角色请求
     */
    @Data
    public static class RevokeRoleRequest {
        /**
         * 用户身份ID (yy_user_identity.id)
         */
        private Long userIdentityId;

        /**
         * 角色ID
         */
        private Long roleId;
    }
}
