package com.youyu.user.application.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.client.UserIdentityFeignClient;
import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.auth.api.dto.ReplaceUserRolesRequest;
import com.youyu.auth.api.dto.ResetIdentityPasswordRequest;
import com.youyu.auth.api.dto.UpdateIdentityStatusRequest;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserType;
import com.youyu.framework.export.provider.ExportDataProvider;
import com.youyu.user.application.converter.EmployeeQueryConverter;
import com.youyu.user.application.dto.CreateEmployeeRequest;
import com.youyu.user.application.dto.EmployeeQueryRequest;
import com.youyu.user.application.dto.ResetEmployeePasswordRequest;
import com.youyu.user.application.dto.UpdateEmployeeRequest;
import com.youyu.user.application.dto.UpdateEmployeeStatusRequest;
import com.youyu.user.application.export.EmployeeExportProvider;
import com.youyu.user.application.export.EmployeeExportRow;
import com.youyu.user.domain.command.UpdateProfileCmd;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.repository.DeptRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import com.youyu.user.interfaces.converter.EmployeeConverter;
import com.youyu.user.interfaces.vo.EmployeeVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import jakarta.annotation.Resource;

/**
 * 员工管理应用服务
 * <p>
 * 所有写操作先做商户归属校验（{@code findById} 已带 {@code merchant_id} 条件），
 * 再拿 {@code identityId} 调 auth 的内部接口。auth 侧不对外暴露等价入口，
 * 避免「拿到 identityId 就能改别人账号」的横向越权。
 */
@Slf4j
@Service
public class EmployeeApplicationService {

    @Resource
    private EmployeeRepository employeeRepository;
    @Resource
    private DeptRepository deptRepository;
    @Resource
    private PostRepository postRepository;
    @Resource
    private UserProfileRepository userProfileRepository;
    @Resource
    private UserIdentityFeignClient userIdentityFeignClient;
    @Resource
    private AuthAccountFeignClient authAccountFeignClient;
    @Resource
    private AuthUserRoleFeignClient authUserRoleFeignClient;
    @Resource
    private OperLogPublisher operLogPublisher;
    /**
     * 创建员工（先落员工拿自增主键，再用它作为业务用户ID创建登录身份）
     * <p>
     * 顺序不能颠倒：{@code yy_employee.identity_id} 有唯一索引不能塞占位值，
     * 而主键是自增的，只有插入后才知道 {@code userId}。
     *
     * @return employeeId 与 identityId
     */
    @Transactional
    public Map<String, Long> createEmployee(CreateEmployeeRequest request) {
        log.info("创建员工，username: {}, deptId: {}, postId: {}",
                request.getUsername(), request.getDeptId(), request.getPostId());

        // 1. 唯一性校验（username / phone / email 全局唯一）
        if (employeeRepository.existsByUsername(request.getUsername())) {
            throw new IllegalArgumentException("用户名已存在: " + request.getUsername());
        }
        if (StringUtils.hasText(request.getPhone()) && employeeRepository.existsByPhone(request.getPhone())) {
            throw new IllegalArgumentException("手机号已被注册: " + request.getPhone());
        }
        if (StringUtils.hasText(request.getEmail()) && employeeRepository.existsByEmail(request.getEmail())) {
            throw new IllegalArgumentException("邮箱已被注册: " + request.getEmail());
        }
        assertPostExists(request.getPostId());
        assertDeptExists(request.getDeptId());

        // 2. 先落员工，拿到自增主键作为 userId
        // 商户归属由当前登录者决定，MerchantScopedRepositoryImpl.save() 会强制覆盖，防请求体伪造
        Employee employee = Employee.create(request.getUsername(), request.getPhone(), request.getEmail(),
                UserContextHolder.getMerchantId(), Boolean.FALSE);
        employee.setDeptId(request.getDeptId());
        employee.setPostId(request.getPostId());
        employee.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        employee.setHireDate(LocalDateTime.now());
        Long employeeId = employeeRepository.save(employee);
        log.info("员工资料创建成功，employeeId: {}, merchantId: {}", employeeId, employee.getMerchantId());

        // 3. 用 employeeId 作为 userId 创建登录身份，并回填 identityId
        Long identityId = null;
        try {
            identityId = createIdentity(employeeId, request);
            employee.bindIdentityId(identityId);
            employeeRepository.update(employee);
            createProfile(identityId, request);
            if (request.getRoleIds() != null && !request.getRoleIds().isEmpty()) {
                replaceRoles(identityId, request.getRoleIds());
            }
        } catch (RuntimeException e) {
            // 本地事务会回滚，但 auth 侧的身份是已提交的，必须补偿删除，否则留下无法登录却占着用户名的孤儿账号
            deleteIdentityQuietly(identityId);
            throw new IllegalStateException("创建登录账号失败: " + e.getMessage(), e);
        }

        Map<String, Long> result = new LinkedHashMap<>();
        result.put("employeeId", employeeId);
        result.put("identityId", identityId);

        publishAudit("创建员工", Map.of("employeeId", employeeId,
                "identityId", identityId, "username", request.getUsername()));
        return result;
    }

    /**
     * 更新员工信息（部门 / 岗位 / 手机号 / 邮箱）
     * <p>
     * 用户名与归属不允许修改，改登录名需要重建身份，不在 P1 范围。
     */
    @Transactional
    public void updateEmployee(UpdateEmployeeRequest request) {
        Employee employee = getEmployeeOrThrow(request.getId());
        log.info("更新员工信息，id: {}", request.getId());

        if (StringUtils.hasText(request.getPhone()) && !request.getPhone().equals(employee.getPhone())) {
            if (employeeRepository.existsByPhone(request.getPhone())) {
                throw new IllegalArgumentException("手机号已被注册: " + request.getPhone());
            }
            employee.setPhone(request.getPhone());
        }
        if (StringUtils.hasText(request.getEmail()) && !request.getEmail().equals(employee.getEmail())) {
            if (employeeRepository.existsByEmail(request.getEmail())) {
                throw new IllegalArgumentException("邮箱已被注册: " + request.getEmail());
            }
            employee.setEmail(request.getEmail());
        }

        assertPostExists(request.getPostId());
        assertDeptExists(request.getDeptId());
        employee.setDeptId(request.getDeptId());
        employee.setPostId(request.getPostId());

        if (request.getStatus() != null && !request.getStatus().equals(employee.getStatus())) {
            syncStatus(employee, request.getStatus(), null);
        }

        employeeRepository.update(employee);
        syncProfile(employee);

        Map<String, Object> auditParams = new LinkedHashMap<>();
        auditParams.put("employeeId", request.getId());
        if (request.getDeptId() != null) {
            auditParams.put("deptId", request.getDeptId());
        }
        if (request.getPostId() != null) {
            auditParams.put("postId", request.getPostId());
        }
        if (request.getStatus() != null) {
            auditParams.put("status", request.getStatus());
        }
        publishAudit("更新员工", auditParams);
    }

    /**
     * 启用 / 禁用员工
     * <p>
     * 登录态的唯一依据是 {@code yy_user_identity.enabled}，本地 {@code status} 只用于列表展示，
     * 所以顺序是「先 auth、后本地」：auth 失败直接抛，本地不落库。
     */
    @Transactional
    public void updateStatus(Long employeeId, UpdateEmployeeStatusRequest request) {
        Employee employee = getEmployeeOrThrow(employeeId);
        syncStatus(employee, request.getStatus(), request.getReason());
        employeeRepository.update(employee);

        Map<String, Object> auditParams = new LinkedHashMap<>();
        auditParams.put("employeeId", employeeId);
        auditParams.put("status", request.getStatus());
        if (StringUtils.hasText(request.getReason())) {
            auditParams.put("reason", request.getReason());
        }
        publishAudit(Integer.valueOf(1).equals(request.getStatus()) ? "启用员工" : "禁用员工", auditParams);
    }

    /**
     * 重置员工密码（管理员操作，不需要原密码），并踢掉全部在线设备
     */
    @Transactional
    public void resetPassword(Long employeeId, ResetEmployeePasswordRequest request) {
        Employee employee = getEmployeeOrThrow(employeeId);
        Result<Void> result = authAccountFeignClient.resetPassword(ResetIdentityPasswordRequest.builder()
                .identityId(employee.getIdentityId())
                .newPassword(request.getNewPassword())
                .build());
        assertSuccess(result, "重置密码失败");

        // 审计只记对象，不记新密码明文
        publishAudit("重置员工密码", Map.of("employeeId", employeeId));
    }

    /**
     * 查询员工已分配的角色ID
     */
    public List<Long> getEmployeeRoles(Long employeeId) {
        Employee employee = getEmployeeOrThrow(employeeId);
        Result<List<Long>> result = authUserRoleFeignClient.getRoleIds(employee.getIdentityId());
        if (!result.isSuccess()) {
            throw new IllegalArgumentException("查询员工角色失败: " + result.getMessage());
        }
        return result.getData();
    }

    /**
     * 幂等替换员工角色（差集增删由 auth 侧完成，事务提交后再失效权限缓存）
     */
    @Transactional
    public void replaceEmployeeRoles(Long employeeId, List<Long> roleIds) {
        Employee employee = getEmployeeOrThrow(employeeId);
        // 主账号掌握商户全部权限，改角色等于把商户管理员降权，先挡住
        if (employee.isOwnerAccount()) {
            throw new IllegalArgumentException("商户主账号的角色不可修改");
        }
        replaceRoles(employee.getIdentityId(), roleIds);

        publishAudit("分配员工角色", Map.of("employeeId", employeeId, "roleIds", roleIds));
    }

    /**
     * 删除员工（逻辑删除），同时删掉登录身份与用户资料
     */
    @Transactional
    public void deleteEmployee(Long id) {
        Employee employee = getEmployeeOrThrow(id);
        log.info("删除员工，id: {}, identityId: {}", id, employee.getIdentityId());

        if (employee.isOwnerAccount()) {
            throw new IllegalArgumentException("商户主账号不可删除");
        }

        Long identityId = employee.getIdentityId();
        if (identityId != null) {
            // 先收账号：顺序反了会出现「员工已删、账号还能登录」的悬空凭证
            replaceRoles(identityId, List.of());
            deleteIdentityQuietly(identityId);
        }
        employeeRepository.removeById(id);
        if (identityId != null) {
            userProfileRepository.removeByIdentityId(identityId);
        }

        publishAudit("删除员工", Map.of("employeeId", id, "username", employee.getUsername()));
    }

    /**
     * 分页查询员工列表
     */
    public Page<EmployeeVO> listEmployees(Page<?> page, EmployeeQueryRequest request) {
        Page<Employee> employeePage = employeeRepository.listPage(
                page, EmployeeQueryConverter.INSTANCE.toQuery(request));
        Page<EmployeeVO> result = new Page<>(employeePage.getCurrent(), employeePage.getSize(), employeePage.getTotal());
        result.setRecords(employeePage.getRecords().stream()
                .map(EmployeeConverter.INSTANCE::toVO)
                .collect(Collectors.toList()));
        return result;
    }

    /**
     * 构建员工导出数据源
     * <p>
     * 与列表共用同一套查询条件与商户边界，导出结果与页面所见一致。
     * 部门/岗位名称在此一次性加载，供导出行翻译 ID 用。
     */
    public ExportDataProvider<EmployeeExportRow> newExportProvider(EmployeeQueryRequest request) {
        return new EmployeeExportProvider(EmployeeQueryConverter.INSTANCE.toQuery(request), employeeRepository,
                deptRepository.listAll(), postRepository.listAll());
    }

    /**
     * 获取员工详情
     */
    public EmployeeVO getEmployee(Long id) {
        return EmployeeConverter.INSTANCE.toVO(getEmployeeOrThrow(id));
    }

    // ==================== 内部方法 ====================

    /**
     * 发布操作审计（module 固定 user；事务内调用会延迟到提交后发送，回滚不留"成功"日志）
     */
    private void publishAudit(String operation, Map<String, Object> params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("user")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }

    /**
     * 取员工并校验商户归属；越权访问直接落空，不泄露记录是否存在
     */
    private Employee getEmployeeOrThrow(Long employeeId) {
        if (employeeId == null) {
            throw new IllegalArgumentException("员工ID不能为空");
        }
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new IllegalArgumentException("员工不存在或不属于当前商户"));
    }

    private void assertPostExists(Long postId) {
        if (postId == null) {
            return;
        }
        postRepository.findById(postId)
                .orElseThrow(() -> new IllegalArgumentException("岗位不存在或不属于当前商户"));
    }

    /**
     * 部门必须存在且属于当前商户；不校验会把跨商户 / 不存在的 deptId 写进员工档案
     */
    private void assertDeptExists(Long deptId) {
        if (deptId == null) {
            return;
        }
        deptRepository.findById(deptId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在或不属于当前商户"));
    }

    /**
     * 先改 auth 的登录态，成功后再改本地展示状态
     */
    private void syncStatus(Employee employee, Integer status, String reason) {
        if (employee.isOwnerAccount() && Integer.valueOf(0).equals(status)) {
            throw new IllegalArgumentException("商户主账号不可停用");
        }
        Result<Void> result = authAccountFeignClient.updateStatus(UpdateIdentityStatusRequest.builder()
                .identityId(employee.getIdentityId())
                .enabled(Integer.valueOf(1).equals(status))
                .reason(reason)
                .build());
        assertSuccess(result, "变更账号状态失败");
        employee.setStatus(status);
    }

    private Long createIdentity(Long employeeId, CreateEmployeeRequest request) {
        CreateUserIdentityRequest authRequest = new CreateUserIdentityRequest();
        authRequest.setUserId(employeeId);
        authRequest.setUsername(request.getUsername());
        authRequest.setPassword(request.getPassword());
        authRequest.setPhone(request.getPhone());
        authRequest.setUserType(UserType.STAFF.getValue());
        authRequest.setEnabled(!Integer.valueOf(0).equals(request.getStatus()));

        Result<CreateUserIdentityResponse> result = userIdentityFeignClient.createUserIdentity(authRequest);
        if (!result.isSuccess() || result.getData() == null) {
            throw new IllegalStateException("创建登录身份失败: " + result.getMessage());
        }
        return result.getData().getIdentityId();
    }

    /**
     * 登录信息读的是 {@code yy_user_profile}，员工建完必须同时补一条，否则新建的账号登不进来
     */
    private void createProfile(Long identityId, CreateEmployeeRequest request) {
        UserProfile profile = UserProfile.create(identityId, request.getUsername(), null, request.getPhone());
        // 空串同样要转 null，与 syncProfile 保持一致
        String email = StringUtils.hasText(request.getEmail()) ? request.getEmail() : null;
        String phone = StringUtils.hasText(request.getPhone()) ? request.getPhone() : null;
        profile.updateProfile(UpdateProfileCmd.builder().email(email).phone(phone).build());
        userProfileRepository.save(profile);
    }

    /**
     * 手机号 / 邮箱改了要同步到资料表，否则登录信息与员工档案不一致
     * <p>
     * 空串要转成 null：{@code yy_user_profile} 的 email / phone 有唯一索引，
     * 两条空串会直接撞索引报 500。
     */
    private void syncProfile(Employee employee) {
        if (employee.getIdentityId() == null) {
            return;
        }
        String email = StringUtils.hasText(employee.getEmail()) ? employee.getEmail() : null;
        String phone = StringUtils.hasText(employee.getPhone()) ? employee.getPhone() : null;
        UserProfile profile = userProfileRepository.findByIdentityId(employee.getIdentityId());
        if (profile != null) {
            profile.updateProfile(UpdateProfileCmd.builder().email(email).phone(phone).build());
            userProfileRepository.update(profile);
        }
    }

    private void replaceRoles(Long identityId, List<Long> roleIds) {
        Result<Void> result = authUserRoleFeignClient.replaceRoles(ReplaceUserRolesRequest.builder()
                .identityId(identityId)
                .roleIds(roleIds)
                .build());
        assertSuccess(result, "分配角色失败");
    }

    /**
     * 删除身份只用于失败补偿与删员工，失败不阻断主流程，留给定时清理兜底
     */
    private void deleteIdentityQuietly(Long identityId) {
        if (identityId == null) {
            return;
        }
        try {
            Result<Void> result = authAccountFeignClient.deleteIdentity(identityId);
            if (!result.isSuccess()) {
                log.error("删除身份失败，identityId: {}, message: {}", identityId, result.getMessage());
            }
        } catch (RuntimeException e) {
            log.error("删除身份异常，identityId: {}", identityId, e);
        }
    }

    private void assertSuccess(Result<Void> result, String action) {
        if (!result.isSuccess()) {
            throw new IllegalArgumentException(action + ": " + result.getMessage());
        }
    }
}
