package com.youyu.user.application.service;

import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.dto.ReplaceUserRolesRequest;
import com.youyu.auth.api.dto.ResetIdentityPasswordRequest;
import com.youyu.auth.api.dto.UpdateIdentityStatusRequest;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.auth.api.dto.EmployeeAccountCreatedMessage;
import com.youyu.common.exception.GenericErrorCode;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.common.util.PasswordUtil;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.Page;
import com.youyu.framework.export.provider.ExportDataProvider;
import com.youyu.user.api.constant.UserErrorCode;
import com.youyu.user.api.dto.EmployeeAccountCreateMessage;
import com.youyu.user.application.converter.EmployeeQueryConverter;
import com.youyu.user.application.dto.CreateEmployeeRequest;
import com.youyu.user.application.event.EmployeeAccountEventPublisher;
import com.youyu.user.application.dto.EmployeeQueryRequest;
import com.youyu.user.application.dto.ResetEmployeePasswordRequest;
import com.youyu.user.application.dto.UpdateEmployeeRequest;
import com.youyu.user.application.dto.UpdateEmployeeStatusRequest;
import com.youyu.user.application.export.EmployeeExportProvider;
import com.youyu.user.application.export.EmployeeExportRow;
import com.youyu.user.api.constant.UserI18nKey;
import com.youyu.user.domain.command.UpdateProfileCmd;
import com.youyu.user.domain.model.Dept;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.model.Post;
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
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.i18n.AssertParam;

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
    private AuthAccountFeignClient authAccountFeignClient;
    @Resource
    private EmployeeAccountEventPublisher employeeAccountEventPublisher;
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
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_USERNAME_EXISTS,  request.getUsername());
        }
        if (StringUtils.hasText(request.getPhone()) && employeeRepository.existsByPhone(request.getPhone())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_PHONE_REGISTERED,  request.getPhone());
        }
        if (StringUtils.hasText(request.getEmail()) && employeeRepository.existsByEmail(request.getEmail())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_EMAIL_REGISTERED,  request.getEmail());
        }
        assertPostExists(request.getPostId());
        assertDeptExists(request.getDeptId());

        // 2. 先落员工，拿到自增主键作为 userId
        // 商户归属由当前登录者决定，MybatisPlusMetaObjectHandler 会强制覆盖，防请求体伪造
        Employee employee = Employee.create(request.getUsername(), request.getPhone(), request.getEmail(),
                UserContextHolder.getMerchantId(), Boolean.FALSE);
        employee.setDeptId(request.getDeptId());
        employee.setPostId(request.getPostId());
        employee.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        employee.setHireDate(LocalDateTime.now());
        Long employeeId = employeeRepository.save(employee);
        log.info("员工资料创建成功，employeeId: {}, merchantId: {}", employeeId, employee.getMerchantId());

        // 3. 账号异步创建：事件在本地事务提交后发出（afterCommit），auth 建好身份再发回执
        //    密码先本地 BCrypt——明文不能进 MQ：Stream 条目不会因消费而删除，会一直留在 Redis 里
        employeeAccountEventPublisher.publishCreate(new EmployeeAccountCreateMessage(
                employeeId,
                request.getUsername(),
                PasswordUtil.encode(request.getPassword()),
                !Integer.valueOf(0).equals(request.getStatus()),
                request.getRoleIds(),
                employee.getMerchantId()));

        Map<String, Long> result = new LinkedHashMap<>();
        result.put("employeeId", employeeId);
        // 返回结构保持不变；此刻账号尚未建好，identityId 由回执事件回填（列表里看到的就是这一列）
        result.put("identityId", null);

        publishAudit("创建员工", Map.of("employeeId", employeeId, "username", request.getUsername()));
        return result;
    }

    /**
     * 回填异步创建的登录账号（消费 auth 的「账号创建完成」事件）
     * <p>
     * 幂等设计（消息是「至少一次」语义）：
     * <ul>
     *   <li>{@code identity_id} 已回填且一致 → 跳过，不一致则拒绝覆盖并告警</li>
     *   <li>资料已存在 → 跳过</li>
     *   <li>角色走差集替换，重复执行结果不变</li>
     * </ul>
     * 任一步失败都抛出去，由框架重试整条消息，重试时前面的步骤会被上面的判断跳过。
     *
     * @param message 账号创建完成事件
     */
    @Transactional
    public void bindAccount(EmployeeAccountCreatedMessage message) {
        Employee employee = employeeRepository.findById(message.employeeId()).orElse(null);
        if (employee == null) {
            // 员工已删：不补建账号
            log.warn("账号创建事件到达但员工不存在（可能已删除），忽略，employeeId: {}", message.employeeId());
            return;
        }
        if (employee.getIdentityId() == null) {
            employee.bindIdentityId(message.identityId());
            employeeRepository.update(employee);
        } else if (!employee.getIdentityId().equals(message.identityId())) {
            log.error("员工已绑定其他身份，拒绝覆盖，employeeId: {}, 已绑定: {}, 事件携带: {}",
                    message.employeeId(), employee.getIdentityId(), message.identityId());
            return;
        }

        if (userProfileRepository.findByIdentityId(message.identityId()) == null) {
            createProfile(employee, message.identityId());
        }
        if (message.roleIds() != null && !message.roleIds().isEmpty()) {
            replaceRoles(message.identityId(), message.roleIds());
        }
        log.info("员工账号绑定完成，employeeId: {}, identityId: {}",
                message.employeeId(), message.identityId());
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
                throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_PHONE_REGISTERED,  request.getPhone());
            }
            employee.setPhone(request.getPhone());
        }
        if (StringUtils.hasText(request.getEmail()) && !request.getEmail().equals(employee.getEmail())) {
            if (employeeRepository.existsByEmail(request.getEmail())) {
                throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.USER_EMAIL_REGISTERED,  request.getEmail());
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
        assertSuccess(result);

        // 审计只记对象，不记新密码明文
        publishAudit("重置员工密码", Map.of("employeeId", employeeId));
    }

    /**
     * 查询员工已分配的角色ID
     */
    public List<Long> getEmployeeRoles(Long employeeId) {
        Employee employee = getEmployeeOrThrow(employeeId);
        Result<List<Long>> result = authUserRoleFeignClient.getRoleIds(employee.getIdentityId());
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
        if (result.getData() == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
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
            throw ClientFaultException.of(UserErrorCode.MERCHANT_OWNER_PROTECTED);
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
            throw ClientFaultException.withKey(UserErrorCode.MERCHANT_OWNER_PROTECTED, UserI18nKey.EMPLOYEE_OWNER_NOT_DELETABLE);
        }

        Long identityId = employee.getIdentityId();
        if (identityId != null) {
            // 先收账号：顺序反了会出现「员工已删、账号还能登录」的悬空凭证
            replaceRoles(identityId, List.of());
            // 删除路径 fail-closed：删不掉账号就整体回滚，不留下能登录的已删员工
            deleteIdentityOrThrow(identityId);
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
        // 原地替换元素：不新建 Page、不新建 list
        return employeePage.transform(EmployeeConverter.INSTANCE::toVO);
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
     * <p>
     * {@code findById} 在平台视角下不带 {@code merchant_id} 条件（基类把平台当"不受限"），
     * 所以必须在这里补一次归属判断：平台员工只能操作平台员工，商户员工只能操作本店员工。
     * 不补的话，平台用户管理页可以改任意商户员工的部门/岗位/状态。
     */
    private Employee getEmployeeOrThrow(Long employeeId) {
        AssertParam.assertNotNull(employeeId, UserI18nKey.EMPLOYEE_ID_REQUIRED);
        Employee employee = employeeRepository.findById(employeeId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.EMPLOYEE_NOT_FOUND));
        assertOwnedByCurrentMerchant(employee.getMerchantId());
        return employee;
    }

    private void assertPostExists(Long postId) {
        if (postId == null) {
            return;
        }
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.POST_NOT_IN_MERCHANT));
        assertOwnedByCurrentMerchant(post.getMerchantId());
    }

    /**
     * 部门必须存在且属于当前商户；不校验会把跨商户 / 不存在的 deptId 写进员工档案
     */
    private void assertDeptExists(Long deptId) {
        if (deptId == null) {
            return;
        }
        Dept dept = deptRepository.findById(deptId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, UserI18nKey.DEPARTMENT_NOT_IN_MERCHANT));
        assertOwnedByCurrentMerchant(dept.getMerchantId());
    }

    /**
     * 目标记录的商户归属必须与当前登录者一致
     * <p>
     * 员工、部门、岗位三张表在平台视角下都查得到全量数据（仓储层把平台当"不受限"），
     * 只靠 {@code findById} 不足以防住跨商户读写，所以统一在这里对比归属。
     *
     * @param recordMerchantId 目标记录的 {@code merchant_id}，null 视为平台
     */
    private void assertOwnedByCurrentMerchant(Long recordMerchantId) {
        Long current = UserContextHolder.getMerchantId();
        long target = recordMerchantId == null ? 0L : recordMerchantId;
        AssertParam.assertTrue(current != null && current == target, UserI18nKey.EMPLOYEE_NOT_FOUND);
    }

    /**
     * 先改 auth 的登录态，成功后再改本地展示状态
     */
    private void syncStatus(Employee employee, Integer status, String reason) {
        if (employee.isOwnerAccount() && Integer.valueOf(0).equals(status)) {
            throw ClientFaultException.withKey(UserErrorCode.MERCHANT_OWNER_PROTECTED, UserI18nKey.EMPLOYEE_OWNER_NOT_DISABLE);
        }
        Result<Void> result = authAccountFeignClient.updateStatus(UpdateIdentityStatusRequest.builder()
                .identityId(employee.getIdentityId())
                .enabled(Integer.valueOf(1).equals(status))
                .reason(reason)
                .build());
        assertSuccess(result);
        employee.setStatus(status);
    }

    /**
     * 登录信息读的是 {@code yy_user_profile}，账号建好必须补一条，否则账号登不进来
     * <p>
     * 字段取自员工档案：事件里只带 employeeId，phone / email 以本地这行为准，避免两处不一致。
     */
    private void createProfile(Employee employee, Long identityId) {
        UserProfile profile = UserProfile.create(identityId, employee.getUsername(), null, employee.getPhone());
        // 空串同样要转 null，与 syncProfile 保持一致
        String email = StringUtils.hasText(employee.getEmail()) ? employee.getEmail() : null;
        String phone = StringUtils.hasText(employee.getPhone()) ? employee.getPhone() : null;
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
        assertSuccess(result);
    }

    /**
     * 删除身份（删除员工用）：失败必须抛，让本地事务整体回滚
     * <p>
     * 这里失败就回滚，员工和账号都还在，管理员重试即可；
     * 反过来放行会留下「员工已删、账号仍能登录」的悬空凭证，属于安全问题而不是脏数据。
     * <p>
     * auth 侧 {@code yy_user_identity} 走的是物理删除（{@code UserIdentityDO} 继承 {@code BaseDO}），
     * 删不存在的行影响 0 行、不报错，所以超时后重试是幂等的。
     */
    private void deleteIdentityOrThrow(Long identityId) {
        if (identityId == null) {
            return;
        }
        Result<Void> result = authAccountFeignClient.deleteIdentity(identityId);
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
    }

    private void assertSuccess(Result<Void> result) {
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
    }
}
