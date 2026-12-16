package com.youyu.user.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.user.api.constant.UserI18nKey;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.youyu.auth.api.client.AuthAccountFeignClient;
import com.youyu.auth.api.client.AuthRoleFeignClient;
import com.youyu.auth.api.client.AuthUserRoleFeignClient;
import com.youyu.auth.api.client.UserIdentityFeignClient;
import com.youyu.auth.api.dto.CreateUserIdentityRequest;
import com.youyu.auth.api.dto.CreateUserIdentityResponse;
import com.youyu.auth.api.dto.InitializeMerchantRolesRequest;
import com.youyu.auth.api.dto.ReplaceUserRolesRequest;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserType;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.exception.RemoteFaultException;
import com.youyu.common.model.Result;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.user.application.dto.CreateMerchantRequest;
import com.youyu.user.domain.command.CreateDeptCmd;
import com.youyu.user.domain.command.UpdateProfileCmd;
import com.youyu.user.domain.model.Dept;
import com.youyu.user.domain.model.Employee;
import com.youyu.user.domain.model.Merchant;
import com.youyu.user.domain.model.Post;
import com.youyu.user.domain.model.UserProfile;
import com.youyu.user.domain.repository.DeptRepository;
import com.youyu.user.domain.repository.EmployeeRepository;
import com.youyu.user.domain.repository.MerchantRepository;
import com.youyu.user.domain.repository.PostRepository;
import com.youyu.user.domain.repository.UserProfileRepository;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import jakarta.annotation.Resource;
import com.youyu.common.exception.ClientFaultException;

/**
 * 商户开通编排
 * <p>
 * 一次调用完成 5 件事，任何一步失败都要回到「没有这个商户」的状态：
 * <ol>
 *   <li>{@code yy_merchant}：商户主数据</li>
 *   <li>{@code yy_sys_dept}：商户根部门（parent_id=0）</li>
 *   <li>{@code yy_sys_post}：默认岗位（商户管理员）</li>
 *   <li>{@code yy_employee}：主账号员工档案（{@code owner=1}）</li>
 *   <li>auth 侧：登录身份 + 用户资料 + 三个内置角色（主账号 / 管理员 / 普通员工）</li>
 * </ol>
 * <b>跨库写怎么保证一致</b>：本地 4 张表在同一事务里，失败自动回滚；
 * auth 侧的身份与角色是远程已提交的，只能靠补偿删除（{@code deleteIdentityQuietly} /
 * {@code deleteMerchantRolesQuietly}）。这也是项目里仅有的两处跨服务写之一，
 * 不引入分布式事务框架（见待办清单结论）。
 * <p>
 * <b>为什么默认部门 / 岗位是必须的</b>：员工建档要带 dept/post，
 * 若开出来的是空商户，管理员登录后第一件事就是「没有部门可选」而卡住。
 * <b>为什么默认角色是必须的</b>：主账号必须先拿到 {@code MERCHANT_OWNER} 才能进后台配自己的人员，
 * 不预置的话新商户是一片空白且无从配置（先有鸡还是先有蛋）。
 */
@Slf4j
@Service
public class MerchantOnboardingService {

    /** 默认根部门编码（同商户内唯一，由 uk_merchant_dept_code_delete_time 保证） */
    private static final String DEFAULT_DEPT_CODE = "ROOT";

    /** 默认岗位编码 */
    private static final String DEFAULT_POST_CODE = "MERCHANT_MANAGER";

    @Resource
    private MerchantRepository merchantRepository;
    @Resource
    private DeptRepository deptRepository;
    @Resource
    private PostRepository postRepository;
    @Resource
    private EmployeeRepository employeeRepository;
    @Resource
    private UserProfileRepository userProfileRepository;
    @Resource
    private UserIdentityFeignClient userIdentityFeignClient;
    @Resource
    private AuthUserRoleFeignClient authUserRoleFeignClient;
    @Resource
    private AuthRoleFeignClient authRoleFeignClient;
    @Resource
    private AuthAccountFeignClient authAccountFeignClient;
    @Resource
    private OperLogPublisher operLogPublisher;
    /**
     * 开通商户并初始化主账号
     *
     * @return merchantId / employeeId / identityId / deptId / postId
     */
    @Transactional
    public Map<String, Long> createMerchant(CreateMerchantRequest request) {
        if (!UserContextHolder.getUserInfo().isPlatformStaff()) {
            throw PermissionException.of(UserI18nKey.MERCHANT_ONBOARDING_PLATFORM_ONLY);
        }
        if (merchantRepository.existsByCode(request.getMerchantCode())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.MERCHANT_CODE_EXISTS,  request.getMerchantCode());
        }
        if (employeeRepository.existsByUsername(request.getOwnerUsername())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.MERCHANT_ONBOARDING_OWNER_USERNAME_EXISTS,  request.getOwnerUsername());
        }
        if (StringUtils.hasText(request.getOwnerPhone()) && employeeRepository.existsByPhone(request.getOwnerPhone())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.MERCHANT_ONBOARDING_OWNER_PHONE_REGISTERED,  request.getOwnerPhone());
        }
        if (StringUtils.hasText(request.getOwnerEmail()) && employeeRepository.existsByEmail(request.getOwnerEmail())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, UserI18nKey.MERCHANT_ONBOARDING_OWNER_EMAIL_REGISTERED,  request.getOwnerEmail());
        }

        // 1. 商户
        Merchant merchant = Merchant.create(
                request.getMerchantName(),
                request.getMerchantCode(),
                request.getDescription(),
                request.getContactName(),
                request.getContactPhone());
        if (request.getLogo() != null) {
            merchant.setLogo(request.getLogo());
        }
        if (request.getBanner() != null) {
            merchant.setBanner(request.getBanner());
        }
        if (request.getStatus() != null) {
            merchant.setStatus(request.getStatus());
        }
        Long merchantId = merchantRepository.save(merchant);
        log.info("商户主数据创建成功，merchantId: {}, code: {}", merchantId, request.getMerchantCode());

        // 2. 默认部门 / 默认岗位：平台员工写入时 fillMerchantId 不会覆盖显式指定的 merchantId
        Dept rootDept = Dept.create(merchantId,
                new CreateDeptCmd(0L, request.getMerchantName() + "总部", DEFAULT_DEPT_CODE, null, null, null, 1));
        Long deptId = deptRepository.save(rootDept);
        Post defaultPost = Post.create(merchantId, DEFAULT_POST_CODE, "商户管理员", 1, "开通商户时自动创建");
        Long postId = postRepository.save(defaultPost);

        // 3. 主账号员工档案（先落库拿自增ID，再作为 auth 的 userId）
        Employee owner = Employee.create(request.getOwnerUsername(),
                blankToNull(request.getOwnerPhone()), blankToNull(request.getOwnerEmail()),
                merchantId, Boolean.TRUE);
        owner.setDeptId(deptId);
        owner.setPostId(postId);
        owner.setStatus(1);
        owner.setHireDate(LocalDateTime.now());
        Long employeeId = employeeRepository.save(owner);
        log.info("主账号档案创建成功，employeeId: {}, merchantId: {}", employeeId, merchantId);

        // 4. auth 侧：身份 + 资料 + 角色模板（失败要补偿删除已建身份与角色）
        Long identityId = null;
        try {
            identityId = createIdentity(employeeId, merchantId, request);
            owner.bindIdentityId(identityId);
            employeeRepository.update(owner);
            createProfile(identityId, request);
            initializeMerchantRoles(merchantId, identityId);
        } catch (RuntimeException e) {
            // 顺序：先摘 user_role 行，再删角色，最后删身份。
            // 只删身份会留下指向不存在身份的 yy_user_role 脏行；只删角色会留下指向空角色的绑定行
            clearRolesQuietly(identityId);
            deleteMerchantRolesQuietly(merchantId);
            deleteIdentityQuietly(identityId);
            log.error("开通商户失败，auth 侧数据已回滚，merchantId: {}, employeeId: {}",
                    merchantId, employeeId, e);
            throw e;
        }

        Map<String, Long> result = new LinkedHashMap<>();
        result.put("merchantId", merchantId);
        result.put("employeeId", employeeId);
        result.put("identityId", identityId);
        result.put("deptId", deptId);
        result.put("postId", postId);

        operLogPublisher.publish(OperLogMessage.builder()
                .module("user")
                .operation("开通商户")
                .params(OperLogParams.of(result))
                .build());
        log.info("商户开通完成，merchantId: {}, ownerIdentityId: {}", merchantId, identityId);
        return result;
    }

    private Long createIdentity(Long employeeId, Long merchantId, CreateMerchantRequest request) {
        CreateUserIdentityRequest authRequest = new CreateUserIdentityRequest();
        authRequest.setUserId(employeeId);
        authRequest.setUsername(request.getOwnerUsername());
        authRequest.setPassword(request.getOwnerPassword());
        authRequest.setPhone(request.getOwnerPhone());
        authRequest.setUserType(UserType.STAFF.getValue());
        // 身份也要带商户归属：auth 侧校验角色归属时只看得到身份表
        authRequest.setMerchantId(merchantId);
        authRequest.setEnabled(true);

        Result<CreateUserIdentityResponse> result = userIdentityFeignClient.createUserIdentity(authRequest);
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
        if (result.getData() == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        return result.getData().getIdentityId();
    }

    /**
     * 登录信息读 {@code yy_user_profile}，漏建会导致主账号登不进来
     */
    private void createProfile(Long identityId, CreateMerchantRequest request) {
        UserProfile profile = UserProfile.create(identityId, request.getOwnerUsername(), null,
                blankToNull(request.getOwnerPhone()));
        profile.updateProfile(UpdateProfileCmd.builder()
                .email(blankToNull(request.getOwnerEmail()))
                .phone(blankToNull(request.getOwnerPhone()))
                .build());
        userProfileRepository.save(profile);
    }

    /**
     * 初始化本商户的三个内置角色（主账号 / 管理员 / 普通员工），并把主账号绑到 {@code MERCHANT_OWNER}。
     * 角色是租户私有数据，每家单独一条，避免多个商户共用角色。
     */
    private void initializeMerchantRoles(Long merchantId, Long identityId) {
        Result<Long> result = authRoleFeignClient.initializeMerchantRoles(
                InitializeMerchantRolesRequest.builder()
                        .merchantId(merchantId)
                        .ownerIdentityId(identityId)
                        .build());
        if (result == null) {
            throw RemoteFaultException.serverFault(GenericErrorCode.INTERNAL_ERROR, null);
        }
        if (!result.isSuccess()) {
            throw RemoteFaultException.passThrough(result);
        }
    }

    /**
     * 补偿时先摘掉角色（不清会留下指向已删身份的脏行），失败只记日志
     */
    private void clearRolesQuietly(@Nullable Long identityId) {
        if (identityId == null) {
            return;
        }
        try {
            authUserRoleFeignClient.replaceRoles(ReplaceUserRolesRequest.builder()
                    .identityId(identityId)
                    .roleIds(List.of())
                    .build());
        } catch (RuntimeException e) {
            log.error("开通商户补偿清理角色异常，identityId: {}", identityId, e);
        }
    }

    /**
     * 补偿删除本商户的角色，失败只记日志（留给人工清理兜底）
     */
    private void deleteMerchantRolesQuietly(Long merchantId) {
        if (merchantId == null) {
            return;
        }
        try {
            Result<Void> result = authRoleFeignClient.deleteMerchantRoles(merchantId);
            if (!result.isSuccess()) {
                log.error("开通商户补偿删除角色失败，merchantId: {}, message: {}", merchantId, result.getMessage());
            }
        } catch (RuntimeException e) {
            log.error("开通商户补偿删除角色异常，merchantId: {}", merchantId, e);
        }
    }

    /**
     * 补偿删除远程身份，失败不阻断（留给定时清理兜底），但要留 error 日志
     */
    private void deleteIdentityQuietly(@Nullable Long identityId) {
        if (identityId == null) {
            return;
        }
        try {
            Result<Void> result = authAccountFeignClient.deleteIdentity(identityId);
            if (!result.isSuccess()) {
                log.error("开通商户补偿删除身份失败，identityId: {}, message: {}", identityId, result.getMessage());
            }
        } catch (RuntimeException e) {
            log.error("开通商户补偿删除身份异常，identityId: {}", identityId, e);
        }
    }

    private String blankToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }
}
