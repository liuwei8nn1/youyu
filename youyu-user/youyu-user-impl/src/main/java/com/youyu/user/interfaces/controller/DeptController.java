package com.youyu.user.interfaces.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import com.youyu.user.application.dto.CreateDeptRequest;
import com.youyu.user.application.dto.UpdateDeptRequest;
import com.youyu.user.application.service.DeptApplicationService;
import com.youyu.user.interfaces.vo.DeptVO;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import jakarta.annotation.Resource;

/**
 * 部门管理控制器
 * <p>
 * 每个方法显式声明 {@code userType = UserType.STAFF}：方法级注解一旦存在，
 * 类级 {@code @Permission} 完全不参与，不留“以为有兜底”的错觉。
 */
@Slf4j
@Tag(name = "部门管理", description = "部门管理")
@RestController
@RequestMapping("/dept")
public class DeptController {

    @Resource
    private DeptApplicationService deptApplicationService;
    /**
     * 创建部门
     */
    @Operation(summary = "创建部门")
    @PostMapping("/create")
    @Permission(value = "dept:create", userType = UserType.STAFF)
    public Result<Long> createDept(@Valid @RequestBody CreateDeptRequest request) {
        return Result.success(deptApplicationService.createDept(request));
    }

    /**
     * 更新部门
     */
    @Operation(summary = "更新部门")
    @PostMapping("/update")
    @Permission(value = "dept:update", userType = UserType.STAFF)
    public Result<Void> updateDept(@Valid @RequestBody UpdateDeptRequest request) {
        deptApplicationService.updateDept(request);
        return Result.success();
    }

    /**
     * 删除部门
     */
    @Operation(summary = "删除部门")
    @PostMapping("/delete")
    @Permission(value = "dept:delete", userType = UserType.STAFF)
    public Result<Void> deleteDept(@RequestParam Long deptId) {
        deptApplicationService.deleteDept(deptId);
        return Result.success();
    }

    /**
     * 获取部门树
     */
    @Operation(summary = "获取部门树")
    @GetMapping("/tree")
    @Permission(value = "dept:view", userType = UserType.STAFF)
    public Result<List<DeptVO>> getDeptTree() {
        List<DeptVO> depts = deptApplicationService.getDeptTree();
        return Result.success(depts);
    }

    /**
     * 获取所有部门（平铺列表）
     */
    @Operation(summary = "获取所有部门（平铺列表）")
    @GetMapping("/all")
    @Permission(value = "dept:view", userType = UserType.STAFF)
    public Result<List<DeptVO>> getAllDepts() {
        List<DeptVO> depts = deptApplicationService.getAllDepts();
        return Result.success(depts);
    }
}
