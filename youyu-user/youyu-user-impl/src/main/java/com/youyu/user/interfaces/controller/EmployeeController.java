package com.youyu.user.interfaces.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.model.Menu;
import com.youyu.auth.api.model.Permission;
import com.youyu.common.model.Result;
import com.youyu.common.context.UserType;
import com.youyu.framework.context.web.resolver.ProxyRequest;
import com.youyu.framework.export.annotation.Export;
import com.youyu.framework.export.interceptor.ExportContextHolder;
import com.youyu.user.application.dto.CreateEmployeeRequest;
import com.youyu.user.application.dto.ImportEmployeesRequest;
import com.youyu.user.application.dto.ImportEmployeesResult;
import com.youyu.user.application.dto.ReplaceEmployeeRolesRequest;
import com.youyu.user.application.dto.ResetEmployeePasswordRequest;
import com.youyu.user.application.dto.UpdateEmployeeRequest;
import com.youyu.user.application.dto.UpdateEmployeeStatusRequest;
import com.youyu.user.application.service.EmployeeApplicationService;
import com.youyu.user.application.service.EmployeeImportService;
import com.youyu.user.infrastructure.persistence.entity.EmployeeDO;
import com.youyu.user.interfaces.vo.EmployeeVO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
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

    /**
     * 请求来源入口参数：{@code scene=system} 表示「用户管理」（平台），{@code scene=org} 表示「员工管理」。
     * <p>
     * 走 URL query 而非 body，因为 {@code PermissionCodeResolver} 从
     * {@code request.getParameter} 取值，query/form 都覆盖，且 query 参与网关签名，不可篡改。
     */
    private static final String PARAM_SCENE = "scene";
    private static final String SCENE_SYSTEM = "system";
    private static final String SCENE_ORG = "org";

    private final EmployeeApplicationService employeeApplicationService;
    private final EmployeeImportService employeeImportService;

    /**
     * 批量导入员工（服务端只收 JSON，xls/xlsx 由前端解析成行）
     * <p>
     * 逐行独立事务：返回「成功数 + 失败行号 / 原因」，不因一行失败整批回滚。
     * 权限与单个创建一致（按 {@code scene} 分流）。
     */
    @PostMapping("/import")
    @Permission(value = "employee:create", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-批量导入", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:create"),
                    @Menu(name = "员工管理-批量导入", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:create")
            })
    public Result<ImportEmployeesResult> importEmployees(@Valid @RequestBody ImportEmployeesRequest request) {
        return Result.success(employeeImportService.importEmployees(request.getRows()));
    }

    /**
     * 创建员工（同时创建登录账号）
     * <p>
     * 权限按入口分流：用户管理页带 {@code scene=system} 校验 {@code system:user:create}，
     * 员工管理页带 {@code scene=org}（或使用旧前端不带）校验 {@code employee:create}。
     */
    @PostMapping("/create")
    @Permission(value = "employee:create", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-新增", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:create"),
                    @Menu(name = "员工管理-新增", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:create")
            })
    public Result<Map<String, Long>> createEmployee(@Valid @RequestBody CreateEmployeeRequest request) {
        return Result.success(employeeApplicationService.createEmployee(request));
    }

    /**
     * 更新员工（编辑，含状态字段）
     * <p>
     * 「禁用 / 启用」走 {@link #updateStatus}，与编辑共用同一权限码，不单独拆。
     */
    @PostMapping("/update")
    @Permission(value = "employee:update", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-编辑", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:update"),
                    @Menu(name = "员工管理-编辑", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:update")
            })
    public Result<Void> updateEmployee(@Valid @RequestBody UpdateEmployeeRequest request) {
        employeeApplicationService.updateEmployee(request);
        return Result.success();
    }

    /**
     * 删除员工
     */
    @PostMapping("/delete")
    @Permission(value = "employee:delete", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-删除", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:delete"),
                    @Menu(name = "员工管理-删除", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:delete")
            })
    public Result<Void> deleteEmployee(@RequestParam("id") Long id) {
        employeeApplicationService.deleteEmployee(id);
        return Result.success();
    }

    /**
     * 启用 / 禁用员工（复用「修改」权限）
     */
    @PostMapping("updateStatus")
    @Permission(value = "employee:update", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-启用禁用", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:update"),
                    @Menu(name = "员工管理-启用禁用", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:update")
            })
    public Result<Void> updateStatus(@Valid @RequestBody UpdateEmployeeStatusRequest request) {
        employeeApplicationService.updateStatus(request.getId(), request);
        return Result.success();
    }

    /**
     * 重置员工密码
     * <p>
     * 独立权限码：重置密码等同于接管账号，不能跟「编辑」合并授权。
     */
    @PostMapping("resetPassword")
    @Permission(value = "employee:update", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-重置密码", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:reset_password"),
                    @Menu(name = "员工管理-重置密码", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:reset_password")
            })
    public Result<Void> resetPassword(@Valid @RequestBody ResetEmployeePasswordRequest request) {
        employeeApplicationService.resetPassword(request.getId(), request);
        return Result.success();
    }

    /**
     * 分页查询员工列表 / 导出员工列表（CSV）——「员工管理」入口（{@code /org/employee}）
     * <p>
     * 查询与导出共用同一接口，导出时前端额外带 {@code export=1}：
     * <ul>
     *   <li>普通请求：返回分页 JSON，数据范围由仓储层按商户边界裁剪</li>
     *   <li>{@code export=1}：登记分批取数 provider，由框架直接写文件流（返回体只是占位）</li>
     * </ul>
     * 查询校验 {@code employee:view}，导出由 {@code export = true} 追加为
     * {@code employee:view:export}。
     * <p>
     * 「用户管理」是另一个入口，用 {@link #listSystemUsers} 而不是参数区分：
     * 两个入口的查询权限本来就不同（这里是 {@code employee:view}，那里是 {@code system:user}），
     * 拆成两个方法后注解各写各的，不需要 {@code menus} + 入参匹配。
     */
    @GetMapping("/list")
    @Permission(value = "employee:view", userType = UserType.STAFF, export = true)
    @Export(i18nPrefix = "export.employee.",
            value = "username,phone,email,deptName,postName,statusLabel,hireDate,createTime",
            filename = "员工列表", type = "user", subType = "employee_export")
    public Result<Page<EmployeeVO>> listEmployees(HttpServletRequest request,
                                                  ProxyRequest q,
                                                  @RequestParam(value = "keyword", required = false) String keyword,
                                                  @RequestParam(value = "deptId", required = false) Long deptId,
                                                  @RequestParam(value = "postId", required = false) Long postId,
                                                  @RequestParam(value = "status", required = false) Integer status) {
        return listOrExport(request, q, keyword, deptId, postId, status);
    }

    /**
     * 分页查询用户列表 / 导出用户列表（CSV）——「用户管理」入口（{@code /system/user}，平台专属）
     * <p>
     * 页面与 {@link #listEmployees} 共用同一个前端组件，数据范围也一致（平台员工全量），
     * 但权限走「用户管理」自己的菜单码 {@code system:user}，
     * 导出追加为 {@code system:user:export}。
     * 这样「只给某人在用户管理里查看/导出」不需要连带授予组织架构下的 {@code employee:view}。
     */
    @GetMapping("systemList")
    @Permission(value = "system:user", userType = UserType.STAFF, export = true)
    @Export(i18nPrefix = "export.employee.",
            value = "username,phone,email,deptName,postName,statusLabel,hireDate,createTime",
            filename = "用户列表", type = "user", subType = "system_user_export")
    public Result<Page<EmployeeVO>> listSystemUsers(HttpServletRequest request,
                                                    ProxyRequest q,
                                                    @RequestParam(value = "keyword", required = false) String keyword,
                                                    @RequestParam(value = "deptId", required = false) Long deptId,
                                                    @RequestParam(value = "postId", required = false) Long postId,
                                                    @RequestParam(value = "status", required = false) Integer status) {
        return listOrExport(request, q, keyword, deptId, postId, status);
    }

    /**
     * 两个入口共用的查询/导出逻辑：底层完全一致，差异只在权限码。
     */
    private Result<Page<EmployeeVO>> listOrExport(HttpServletRequest request,
                                                  ProxyRequest q,
                                                  String keyword,
                                                  Long deptId,
                                                  Long postId,
                                                  Integer status) {
        if (ExportContextHolder.isExportRequest(request)) {
            // 数据由 provider 分批取数，返回体只是占位
            ExportContextHolder.setProvider(request,
                    employeeApplicationService.newExportProvider(keyword, deptId, postId, status));
            return Result.<Page<EmployeeVO>>success(null);
        }
        Page<EmployeeDO> page = q.getPage();
        return Result.success(employeeApplicationService.listEmployees(page, keyword, deptId, postId, status));
    }

    /**
     * 获取员工详情
     */
    @GetMapping("detail")
    @Permission(value = "employee:view", userType = UserType.STAFF,
            menus = @Menu(name = "用户管理-查看", args = {PARAM_SCENE, SCENE_SYSTEM},
                    value = "system:user"))
    public Result<EmployeeVO> getEmployee(@RequestParam("id") Long id) {
        return Result.success(employeeApplicationService.getEmployee(id));
    }

    /**
     * 查询员工已分配的角色ID（编辑弹窗回显用）
     * <p>
     * 「用户管理」入口借道本接口读取角色，因此也按 {@code scene} 分流到 {@code system:user}，
     * 否则只授予用户管理权限的账号打开编辑弹窗会 403。
     */
    @GetMapping("roles")
    @Permission(value = "employee:view", userType = UserType.STAFF,
            menus = @Menu(name = "用户管理-查看", args = {PARAM_SCENE, SCENE_SYSTEM},
                    value = "system:user"))
    public Result<List<Long>> getEmployeeRoles(@RequestParam("id") Long id) {
        return Result.success(employeeApplicationService.getEmployeeRoles(id));
    }

    /**
     * 替换员工角色（幂等，传全量目标角色）
     */
    @PutMapping("replaceRoles")
    @Permission(value = "employee:assign_role", userType = UserType.STAFF,
            menus = {
                    @Menu(name = "用户管理-分配角色", args = {PARAM_SCENE, SCENE_SYSTEM},
                            value = "system:user:assign_role"),
                    @Menu(name = "员工管理-分配角色", args = {PARAM_SCENE, SCENE_ORG},
                            value = "employee:assign_role")
            })
    public Result<Void> replaceEmployeeRoles(@RequestBody ReplaceEmployeeRolesRequest request) {
        employeeApplicationService.replaceEmployeeRoles(request.getId(), request.getRoleIds());
        return Result.success();
    }
}
