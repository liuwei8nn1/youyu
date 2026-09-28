package com.youyu.auth.interfaces.controller;

import java.util.List;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.service.RolePermissionApplicationService;
import com.youyu.auth.interfaces.vo.MenuVO;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

/**
 * 角色权限菜单管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/role-permission")
@RequiredArgsConstructor
public class RolePermissionController {

    private final RolePermissionApplicationService rolePermissionService;

    // ==================== 角色管理 ====================

    /**
     * 创建角色
     */
    @PostMapping("createRole")
    @Permission("role:create")
    public Result<Long> createRole(ProxyRequest q, CreateRoleRequest request) {
        Long roleId = rolePermissionService.createRole(
                request.getRoleCode(),
                request.getRoleName(),
                request.getDescription(),
                request.getUserType(),
                request.getSortOrder()
        );
        return Result.success(roleId);
    }

    /**
     * 更新角色
     */
    @PostMapping("updateRole")
    @Permission("role:update")
    public Result<Void> updateRole(UpdateRoleRequest request) {
        rolePermissionService.updateRole(
                request.getRoleId(),
                request.getRoleName(),
                request.getDescription(),
                request.getUserType(),
                request.getSortOrder()
        );
        return Result.success();
    }

    /**
     * 删除角色
     */
    @PostMapping("deleteRole")
    @Permission("role:delete")
    public Result<Void> deleteRole(@RequestParam(name = "roleId") Long roleId) {
        rolePermissionService.deleteRole(roleId);
        return Result.success();
    }

    /**
     * 查询所有角色
     */
    @GetMapping("roles")
    @Permission("role:view")
    public Result<List<RoleVO>> getAllRoles() {
        List<RoleVO> roles = rolePermissionService.getAllRoles();
        return Result.success(roles);
    }
    
    /**
     * 根据用户类型查询角色
     */
    @GetMapping("/roles/byUserType")
    @Permission("role:view")
    public Result<List<RoleVO>> getRolesByUserType(@RequestParam(name = "userType") Integer userType) {
        List<RoleVO> roles = rolePermissionService.getRolesByUserType(userType);
        return Result.success(roles);
    }

    /**
     * 分页查询角色
     */
    @GetMapping("/roles/page")
    @Permission("role:view")
    public Result<Page<RoleVO>> getRolesPage(ProxyRequest q, @RequestParam(name = "userType", required = false) Integer userType) {
        Page<RoleVO> pageResult = rolePermissionService.getRolesPage(q.getPage(), userType);
        return Result.success(pageResult);
    }

    // ==================== 角色菜单管理 ====================

    /**
     * 为角色分配菜单
     */
    @PostMapping("assignMenus")
    @Permission("role:assign_menu")
    public Result<Void> assignMenus(@RequestBody AssignMenusRequest request) {
        rolePermissionService.assignMenusToRole(request.getRoleId(), request.getMenuIds());
        return Result.success();
    }

    /**
     * 查询角色的菜单
     */
    @GetMapping("getRoleMenus")
    @Permission("role:view")
    public Result<List<MenuVO>> getRoleMenus(@RequestParam(name = "roleId") Long roleId) {
        List<MenuVO> menus = rolePermissionService.getRoleMenus(roleId);
        return Result.success(menus);
    }

    /**
     * 查询所有菜单（用于分配时选择）
     */
    @GetMapping("/menus/all")
    @Permission("menu:view")
    public Result<List<MenuVO>> getAllMenusForAssignment() {
        List<MenuVO> menus = rolePermissionService.getAllMenusForAssignment();
        return Result.success(menus);
    }
    /**
     * 获取当前登录用户的权限码
     * <p>
     * <b>只返回自己的</b>：身份完全取自请求上下文（{@code ProxyRequest} 由
     * {@code GlobalLogFilter} 从可信请求头填充），不接受调用方指定 userId。
     * <p>
     * 需要按任意 userId 查权限码的走
     * {@link com.youyu.auth.interfaces.controller.internal.AuthPermissionInternalController}
     * （服务间 internal 端点，网关不可达）。
     */
    @GetMapping("/getMyPermissions")
    @Permission(Permission.LOGIN)
    public Result<List<String>> getMyPermissions(ProxyRequest q) {
        return Result.success(rolePermissionService.getUserPermissions(q.getUserId(), q.getUserType()));
    }

    // ==================== 菜单管理 ====================

    /**
     * 创建菜单
     */
    @PostMapping("/menus")
    @Permission("menu:create")
    public Result<Long> createMenu(@RequestBody CreateMenuRequest request) {
        Long menuId = rolePermissionService.createMenu(
                request.getParentId(),
                request.getName(),
                request.getPath(),
                request.getComponent(),
                request.getIcon(),
                request.getPermissionCode(),
                request.getType(),
                request.getTargetUserType(),
                request.getVisible(),
                request.getSortOrder(),
                request.getRedirect()
        );
        return Result.success(menuId);
    }

    /**
     * 更新菜单
     */
    @PostMapping("updateMenu")
    @Permission("menu:update")
    public Result<Void> updateMenu(@RequestParam(name = "menuId")  Long menuId, @RequestBody UpdateMenuRequest request) {
        rolePermissionService.updateMenu(
                menuId,
                request.getName(),
                request.getPath(),
                request.getComponent(),
                request.getIcon(),
                request.getPermissionCode(),
                request.getTargetUserType(),
                request.getVisible(),
                request.getSortOrder(),
                request.getRedirect()
        );
        return Result.success();
    }

    /**
     * 删除菜单
     */
    @PostMapping("deleteMenu")
    @Permission("menu:delete")
    public Result<Void> deleteMenu(@RequestParam(name = "menuId") Long menuId) {
        rolePermissionService.deleteMenu(menuId);
        return Result.success();
    }

    /**
     * 获取所有菜单(树形结构)
     */
    @GetMapping("/menus")
    @Permission("menu:view")
    public Result<List<MenuVO>> getAllMenus() {
        List<MenuVO> menus = rolePermissionService.getAllMenus();
        return Result.success(menus);
    }

    /**
     * 获取当前用户的菜单
     */
    @GetMapping("/getUserMenus")
    @Permission(Permission.LOGIN)
    public Result<List<MenuVO>> getUserMenus(ProxyRequest q) {
        List<MenuVO> menus = rolePermissionService.getUserMenus(q.getUserId(),q.getUserType());
        return Result.success(menus);
    }

    // ==================== DTO类 ====================

    @Data
    public static class CreateRoleRequest {
        private String roleCode;
        private String roleName;
        private String description;
        /**
         * @see UserType
         */
        private Integer userType;
        private Integer sortOrder;
    }

    @Data
    public static class UpdateRoleRequest {
        private Long roleId;
        private String roleName;
        private String description;
        /**
         * @see UserType
         */
        private Integer userType;
        private Integer sortOrder;
    }

    @Data
    public static class AssignMenusRequest {
        private Long roleId;
        private List<Long> menuIds;
    }

    @Data
    public static class CreateMenuRequest {
        private Long parentId;
        private String name;
        private String path;
        private String component;
        private String icon;
        private String permissionCode;
        /**
         * 菜单类型: 1-目录, 2-菜单, 3-按钮
         * @see com.youyu.auth.api.model.MenuType
         */
        private Integer type;

        /**
         * @see UserType
         */
        private Integer targetUserType;
        private Integer visible;
        private Integer sortOrder;
        private String redirect;
    }

    @Data
    public static class UpdateMenuRequest {
        private String name;
        private String path;
        private String component;
        private String icon;
        private String permissionCode;
        /**
         * @see UserType
         */
        private Integer targetUserType;
        private Integer visible;
        private Integer sortOrder;
        private String redirect;
    }
}
