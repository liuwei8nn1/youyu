package com.youyu.auth.interfaces.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
    @Permission("role:create")
    public Result<Long> createRole(ProxyRequest q, @Valid CreateRoleRequest request) {
        Long roleId = roleApplicationService.createRole(
                request.getRoleCode(),
                request.getRoleName(),
                request.getDescription(),
                request.getUserType(),
                request.getSortOrder()
        );
        return Result.success(roleId);
    }

    @PostMapping("updateRole")
    @Permission("role:update")
    public Result<Void> updateRole(@Valid UpdateRoleRequest request) {
        roleApplicationService.updateRole(
                request.getRoleId(),
                request.getRoleName(),
                request.getDescription(),
                request.getUserType(),
                request.getSortOrder()
        );
        return Result.success();
    }

    @PostMapping("deleteRole")
    @Permission("role:delete")
    public Result<Void> deleteRole(@RequestParam(name = "roleId") Long roleId) {
        roleApplicationService.deleteRole(roleId);
        return Result.success();
    }

    @GetMapping("roles")
    @Permission("role:view")
    public Result<List<RoleVO>> getAllRoles() {
        List<RoleVO> roles = roleApplicationService.getAllRoles();
        return Result.success(roles);
    }

    @GetMapping("/roles/byUserType")
    @Permission("role:view")
    public Result<List<RoleVO>> getRolesByUserType(@RequestParam(name = "userType") Integer userType) {
        List<RoleVO> roles = roleApplicationService.getRolesByUserType(userType);
        return Result.success(roles);
    }

    @GetMapping("/roles/page")
    @Permission("role:view")
    public Result<Page<RoleVO>> getRolesPage(ProxyRequest q, @RequestParam(name = "userType", required = false) Integer userType) {
        Page<RoleVO> pageResult = roleApplicationService.getRolesPage(q.getPage(), userType);
        return Result.success(pageResult);
    }

    // ==================== 角色菜单管理 ====================

    @PostMapping("assignMenus")
    @Permission("role:assign_menu")
    public Result<Void> assignMenus(@Valid @RequestBody AssignMenusRequest request) {
        roleApplicationService.assignMenusToRole(request.getRoleId(), request.getMenuIds());
        return Result.success();
    }

    @GetMapping("getRoleMenus")
    @Permission("role:view")
    public Result<List<MenuVO>> getRoleMenus(@RequestParam(name = "roleId") Long roleId) {
        List<MenuVO> menus = menuApplicationService.getRoleMenus(roleId);
        return Result.success(menus);
    }

    @GetMapping("/menus/all")
    @Permission("menu:view")
    public Result<List<MenuVO>> getAllMenusForAssignment() {
        List<MenuVO> menus = menuApplicationService.getAllMenusForAssignment();
        return Result.success(menus);
    }

    @GetMapping("/getMyPermissions")
    @Permission(Permission.LOGIN)
    public Result<List<String>> getMyPermissions(ProxyRequest q) {
        return Result.success(menuApplicationService.getUserPermissions(q.getUserId(), q.getUserType()));
    }

    // ==================== 菜单管理 ====================

    @PostMapping("/menus")
    @Permission("menu:create")
    public Result<Long> createMenu(@Valid @RequestBody CreateMenuRequest request) {
        Long menuId = menuApplicationService.createMenu(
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

    @PostMapping("updateMenu")
    @Permission("menu:update")
    public Result<Void> updateMenu(@RequestParam(name = "menuId") Long menuId, @Valid @RequestBody UpdateMenuRequest request) {
        menuApplicationService.updateMenu(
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

    @PostMapping("deleteMenu")
    @Permission("menu:delete")
    public Result<Void> deleteMenu(@RequestParam(name = "menuId") Long menuId) {
        menuApplicationService.deleteMenu(menuId);
        return Result.success();
    }

    @GetMapping("/menus")
    @Permission("menu:view")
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