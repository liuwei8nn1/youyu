package com.youyu.user.interfaces.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.user.application.dto.CreateEmployeeRequest;
import com.youyu.user.application.dto.ReplaceEmployeeRolesRequest;
import com.youyu.user.application.dto.ResetEmployeePasswordRequest;
import com.youyu.user.application.dto.UpdateEmployeeRequest;
import com.youyu.user.application.dto.UpdateEmployeeStatusRequest;
import com.youyu.user.application.service.EmployeeApplicationService;
import com.youyu.user.infrastructure.persistence.entity.EmployeeDO;
import com.youyu.user.interfaces.vo.EmployeeVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 员工管理控制器
 * <p>
 * 每个方法都显式声明 {@code userType = UserType.STAFF}：
 * {@code PermissionCheckAspect} 找到方法级注解后类级完全不参与，
 * 只写 {@code @Permission("employee:view")} 会丢掉员工身份校验。
 */
@Slf4j
@RestController
@RequestMapping("/employee")
@RequiredArgsConstructor
public class EmployeeController {

    private final EmployeeApplicationService employeeApplicationService;

    /**
     * 创建员工（同时创建登录账号）
     */
    @PostMapping("/create")
    @Permission(value = "employee:create", userType = UserType.STAFF)
    public Result<Map<String, Long>> createEmployee(@Valid @RequestBody CreateEmployeeRequest request) {
        return Result.success(employeeApplicationService.createEmployee(request));
    }

    /**
     * 更新员工
     */
    @PostMapping("/update")
    @Permission(value = "employee:update", userType = UserType.STAFF)
    public Result<Void> updateEmployee(@Valid @RequestBody UpdateEmployeeRequest request) {
        employeeApplicationService.updateEmployee(request);
        return Result.success();
    }

    /**
     * 删除员工
     */
    @PostMapping("/delete")
    @Permission(value = "employee:delete", userType = UserType.STAFF)
    public Result<Void> deleteEmployee(@RequestParam("id") Long id) {
        employeeApplicationService.deleteEmployee(id);
        return Result.success();
    }

    /**
     * 启用 / 禁用员工
     */
    @PostMapping("/{id}/status")
    @Permission(value = "employee:update", userType = UserType.STAFF)
    public Result<Void> updateStatus(@PathVariable("id") Long id,
                                     @Valid @RequestBody UpdateEmployeeStatusRequest request) {
        employeeApplicationService.updateStatus(id, request);
        return Result.success();
    }

    /**
     * 重置员工密码
     */
    @PostMapping("/{id}/reset-password")
    @Permission(value = "employee:update", userType = UserType.STAFF)
    public Result<Void> resetPassword(@PathVariable("id") Long id,
                                      @Valid @RequestBody ResetEmployeePasswordRequest request) {
        employeeApplicationService.resetPassword(id, request);
        return Result.success();
    }

    /**
     * 分页查询员工列表
     */
    @GetMapping("/list")
    @Permission(value = "employee:view", userType = UserType.STAFF)
    public Result<Page<EmployeeVO>> listEmployees(ProxyRequest q,
                                                  @RequestParam(value = "keyword", required = false) String keyword,
                                                  @RequestParam(value = "deptId", required = false) Long deptId,
                                                  @RequestParam(value = "postId", required = false) Long postId,
                                                  @RequestParam(value = "status", required = false) Integer status) {
        Page<EmployeeDO> page = q.getPage();
        return Result.success(employeeApplicationService.listEmployees(page, keyword, deptId, postId, status));
    }

    /**
     * 获取员工详情
     */
    @GetMapping("/{id}")
    @Permission(value = "employee:view", userType = UserType.STAFF)
    public Result<EmployeeVO> getEmployee(@PathVariable("id") Long id) {
        return Result.success(employeeApplicationService.getEmployee(id));
    }

    /**
     * 查询员工已分配的角色ID
     */
    @GetMapping("/{id}/roles")
    @Permission(value = "employee:view", userType = UserType.STAFF)
    public Result<List<Long>> getEmployeeRoles(@PathVariable("id") Long id) {
        return Result.success(employeeApplicationService.getEmployeeRoles(id));
    }

    /**
     * 替换员工角色（幂等，传全量目标角色）
     */
    @PutMapping("/{id}/roles")
    @Permission(value = "employee:assign_role", userType = UserType.STAFF)
    public Result<Void> replaceEmployeeRoles(@PathVariable("id") Long id,
                                             @RequestBody ReplaceEmployeeRolesRequest request) {
        employeeApplicationService.replaceEmployeeRoles(id, request.getRoleIds());
        return Result.success();
    }
}
