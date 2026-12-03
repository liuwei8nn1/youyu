package com.youyu.auth.interfaces.controller;

import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.auth.api.model.Menu;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.application.dto.AssignMenusRequest;
import com.youyu.auth.application.dto.CreateMenuRequest;
import com.youyu.auth.application.dto.CreateRoleRequest;
import com.youyu.auth.application.dto.UpdateMenuRequest;
import com.youyu.auth.application.dto.UpdateRoleRequest;
import com.youyu.auth.application.service.MenuApplicationService;
import com.youyu.auth.application.service.RoleApplicationService;
import com.youyu.auth.interfaces.vo.MenuVO;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 角色权限菜单管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/role-permission")
public class RolePermissionController {

    @Resource
    private RoleApplicationService roleApplicationService;
    @Resource
    private MenuApplicationService menuApplicationService;

    // ==================== 角色管理 ====================

    @PostMapping("createRole")
    @Permission(value = "role:create", userType = UserType.STAFF)
    public Result<Long> createRole(@Valid @RequestBody CreateRoleRequest request) {
        return Result.success(roleApplicationService.createRole(request));
    }

    @PostMapping("updateRole")
    @Permission(value = "role:update", userType = UserType.STAFF)
    public Result<Void> updateRole(@Valid @RequestBody UpdateRoleRequest request) {
        roleApplicationService.updateRole(request);
        return Result.success();
    }

    @PostMapping("deleteRole")
    @Permission(value = "role:delete", userType = UserType.STAFF)
    public Result<Void> deleteRole(@RequestParam(name = "roleId") Long roleId) {
        roleApplicationService.deleteRole(roleId);
        return Result.success();
    }

    @GetMapping("roles")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<List<RoleVO>> getAllRoles() {
        List<RoleVO> roles = roleApplicationService.getAllRoles();
        return Result.success(roles);
    }

    /**
     * 当前调用者可分配的角色（员工分配角色弹窗使用）
     * <p>
     * 「用户管理」与「员工管理」共用本接口，权限按 query 的 {@code scene} 分流：
     * {@code scene=system} 校验 {@code system:user:assign_role}，
     * 其余（含未带）校验 {@code employee:assign_role}。
     * 不分流的话，只授予用户管理权限的账号打开编辑弹窗会拉不到角色列表。
     */
    @GetMapping("assignable")
    @Permission(value = "employee:assign_role", userType = UserType.STAFF,
            menus = @Menu(name = "用户管理-分配角色", args = {"scene", "system"},
                    value = "system:user:assign_role"))
    public Result<List<RoleVO>> getAssignableRoles() {
        return Result.success(roleApplicationService.getAssignableRoles());
    }

    @GetMapping("rolesByUserType")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<List<RoleVO>> getRolesByUserType(@RequestParam(name = "userType") Integer userType) {
        List<RoleVO> roles = roleApplicationService.getRolesByUserType(userType);
        return Result.success(roles);
    }

    @GetMapping("rolesPage")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<Page<RoleVO>> getRolesPage(ProxyRequest q, @RequestParam(name = "userType", required = false) Integer userType) {
        Page<RoleVO> pageResult = roleApplicationService.getRolesPage(q.getPage(), userType);
        return Result.success(pageResult);
    }

    // ==================== 角色菜单管理 ====================

    @PostMapping("assignMenus")
    @Permission(value = "role:assign_menu", userType = UserType.STAFF)
    public Result<Void> assignMenus(@Valid @RequestBody AssignMenusRequest request) {
        roleApplicationService.assignMenusToRole(request.getRoleId(), request.getMenuIds());
        return Result.success();
    }

    @GetMapping("getRoleMenus")
    @Permission(value = "role:view", userType = UserType.STAFF)
    public Result<List<MenuVO>> getRoleMenus(@RequestParam(name = "roleId") Long roleId) {
        List<MenuVO> menus = menuApplicationService.getRoleMenus(roleId);
        return Result.success(menus);
    }

    @GetMapping("menusAll")
    @Permission(value = "menu:view", userType = UserType.STAFF)
    public Result<List<MenuVO>> getAllMenusForAssignment() {
        List<MenuVO> menus = menuApplicationService.getAllMenusForAssignment();
        return Result.success(menus);
    }

    /**
     * 角色分配弹窗的菜单候选集
     * <p>
     * 与 {@link #getAllMenusForAssignment()} 同一份数据，但权限码是「分配菜单」而不是「菜单管理」：
     * 商户要能配自己的角色，却不该拥有菜单管理的权限码（那会连带看见菜单定义维护页）。
     */
    @GetMapping("assignableMenus")
    @Permission(value = "role:assign_menu", userType = UserType.STAFF)
    public Result<List<MenuVO>> getAssignableMenus() {
        List<MenuVO> menus = menuApplicationService.getAllMenusForAssignment();
        return Result.success(menus);
    }

    @GetMapping("/getMyPermissions")
    @Permission(Permission.LOGIN)
    public Result<List<String>> getMyPermissions(ProxyRequest q) {
        return Result.success(menuApplicationService.getUserPermissions(q.getUserId(), q.getUserType()));
    }

    // ==================== 菜单管理 ====================

    @PostMapping("createMenu")
    @Permission(value = "menu:create", userType = UserType.STAFF)
    public Result<Long> createMenu(@Valid @RequestBody CreateMenuRequest request) {
        return Result.success(menuApplicationService.createMenu(request));
    }

    @PostMapping("updateMenu")
    @Permission(value = "menu:update", userType = UserType.STAFF)
    public Result<Void> updateMenu(@RequestParam(name = "menuId") Long menuId, @Valid @RequestBody UpdateMenuRequest request) {
        menuApplicationService.updateMenu(menuId, request);
        return Result.success();
    }

    @PostMapping("deleteMenu")
    @Permission(value = "menu:delete", userType = UserType.STAFF)
    public Result<Void> deleteMenu(@RequestParam(name = "menuId") Long menuId) {
        menuApplicationService.deleteMenu(menuId);
        return Result.success();
    }

    @GetMapping("/menus")
    @Permission(value = "menu:view", userType = UserType.STAFF)
    public Result<List<MenuVO>> getAllMenus() {
        List<MenuVO> menus = menuApplicationService.getAllMenus();
        return Result.success(menus);
    }

    @GetMapping("/getUserMenus")
    @Permission(Permission.LOGIN)
    public Result<List<MenuVO>> getUserMenus(ProxyRequest q) {
        List<MenuVO> menus = menuApplicationService.getUserMenus(q.getUserId(), q.getUserType());
        return Result.success(menus);
    }
}
