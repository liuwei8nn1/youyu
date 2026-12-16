package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.exception.BusinessFaultException;

/**
 * 用户-角色管理应用服务
 * <p>
 * 所有分配动作都从 {@code userIdentityId} 反查身份，业务用户ID与用户类型不信任调用方入参，
 * 避免出现 {@code yy_user_role.user_id} 为 null 的脏数据。
 */
@Slf4j
@Service
public class UserRoleApplicationService {

    @Resource
    private UserRoleRepository userRoleRepository;
    @Resource
    private RoleRepository roleRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private RoleApplicationService roleApplicationService;
    // @Lazy 断环：与 MenuApplicationService 同理，避免经 AOP 初始化链构成循环依赖
    @Resource
    @Lazy
    private CacheSyncPublisher cacheSyncPublisher;

    // ==================== 分配 / 撤销 ====================

    /**
     * 差集替换用户的角色
     * <p>
     * 相比「先全删再全加」，差集方式在第二步失败时不会把用户已有权限清空。
     *
     * @param userIdentityId 用户身份ID
     * @param roleIds        目标角色ID列表（null 或空表示清空）
     */
    @Transactional
    public void replaceRoles(Long userIdentityId, List<Long> roleIds) {
        UserIdentity identity = getIdentity(userIdentityId);
        assertStaffIdentity(identity);
        assertNotSelf(identity);

        List<Long> targetRoleIds = roleIds == null ? Collections.emptyList()
                : roleIds.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());

        // 1. 校验目标角色都在可分配范围内（防越权）
        //    判据是「角色归属 == 目标身份归属」，平台管理员也绕不过去
        for (Long roleId : targetRoleIds) {
            Role role = roleRepository.findById(roleId)
                    .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
            roleApplicationService.assertAssignable(role, identity.getMerchantId());
        }

        // 2. 计算差集
        List<Long> currentRoleIds = userRoleRepository.findByUserIdentityId(userIdentityId).stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toList());

        List<Long> toAdd = targetRoleIds.stream()
                .filter(roleId -> !currentRoleIds.contains(roleId))
                .collect(Collectors.toList());
        List<Long> toRemove = currentRoleIds.stream()
                .filter(roleId -> !targetRoleIds.contains(roleId))
                .collect(Collectors.toList());

        // 3. 先加后删
        if (!toAdd.isEmpty()) {
            userRoleRepository.batchSave(toAdd.stream()
                    .map(roleId -> UserRole.create(userIdentityId, identity.getUserId(), identity.getUserType(), roleId))
                    .collect(Collectors.toList()));
        }
        toRemove.forEach(roleId -> userRoleRepository.deleteByUserIdentityIdAndRoleId(userIdentityId, roleId));

        if (toAdd.isEmpty() && toRemove.isEmpty()) {
            log.info("用户 {} 的角色无变化，跳过更新", userIdentityId);
            return;
        }

        log.info("用户 {} 角色更新完成，新增 {} 个，移除 {} 个", userIdentityId, toAdd.size(), toRemove.size());
        cleanPermissionCache(identity.getUserId(), identity.getUserType());
    }

    // 单条分配 / 撤销的方法已删除：全仓库没有调用点，且它们没有「调用者是否有权操作目标用户」的校验，
    // 留着就是一条随时会被接上的越权后门。需要单条操作时统一走 replaceRoles（它校验角色归属）。

    // ==================== 查询 ====================

    /**
     * 查询用户的角色ID列表
     *
     * @param userIdentityId 用户身份ID
     * @return 角色ID列表
     */
    public List<Long> getUserRoleIds(Long userIdentityId) {
        return userRoleRepository.findByUserIdentityId(userIdentityId).stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toList());
    }

    /**
     * 查询用户角色ID列表（对外接口用）
     * <p>
     * 与 {@link #getUserRoleIds(Long)} 的区别是校验身份归属：对外接口的 {@code userIdentityId}
     * 由调用方传入，不校验就能读到别家商户员工的角色。
     * <p>
     * 服务间调用走 {@link #getUserRoleIds(Long)}：Feign 侧没有登录上下文，
     * 且 user 服务已经校验过员工归属。
     */
    public List<Long> getUserRoleIdsChecked(Long userIdentityId) {
        UserIdentity identity = getIdentity(userIdentityId);
        Long currentMerchantId = UserContextHolder.getMerchantId();
        // 平台（0）可读全量：平台「用户管理」列表本来就能看到商户员工，只读不构成越权；
        // 商户只能读本店用户，否则传个 identityId 就能拿到别家的角色配置
        if (currentMerchantId != null && currentMerchantId != MerchantScoped.PLATFORM_MERCHANT_ID) {
            Long targetMerchantId = identity.getMerchantId() == null
                    ? MerchantScoped.PLATFORM_MERCHANT_ID : identity.getMerchantId();
            if (!Objects.equals(targetMerchantId, currentMerchantId)) {
                throw PermissionException.of(AuthI18nKey.AUTH_USER_ROLE_VIEW_OTHER_MERCHANT,  userIdentityId);
            }
        }
        return getUserRoleIds(userIdentityId);
    }

    /**
     * 根据用户ID和用户类型查询角色ID列表
     *
     * @param userId   用户业务ID
     * @param userType 用户类型
     * @return 角色ID列表
     */
    public List<Long> getUserRoleIdsByUserIdAndType(Long userId, Integer userType) {
        return userRoleRepository.findByUserIdAndType(userId, userType).stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toList());
    }

    /**
     * 查询拥有指定角色的用户身份ID列表
     *
     * @param roleId 角色ID
     * @return 用户身份ID列表
     */
    public List<Long> getUsersByRoleId(Long roleId) {
        assertRoleVisible(roleId);
        return userRoleRepository.findByRoleId(roleId).stream()
                .map(UserRole::getUserIdentityId)
                .collect(Collectors.toList());
    }

    /**
     * 统计角色的用户数量
     */
    public int countUsersByRoleId(Long roleId) {
        assertRoleVisible(roleId);
        return userRoleRepository.countByRoleId(roleId);
    }

    /**
     * 检查用户是否拥有指定角色
     */
    public boolean hasRole(Long userIdentityId, Long roleId) {
        assertRoleVisible(roleId);
        return userRoleRepository.existsByUserIdentityIdAndRoleId(userIdentityId, roleId);
    }

    /**
     * 角色可见性：商户只能看本店角色的成员，平台可看平台角色
     * <p>
     * 「按 roleId 直接查」的读接口都要过这一道，否则传别家 roleId 就能数出对方的账号数量。
     */
    private void assertRoleVisible(Long roleId) {
        Long currentMerchantId = UserContextHolder.getMerchantId();
        if (currentMerchantId == null) {
            return;
        }
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
        if (!role.belongsTo(currentMerchantId)) {
            throw PermissionException.of(AuthI18nKey.AUTH_ROLE_VIEW_OTHER_MERCHANT,  role.getRoleCode());
        }
    }

    // ==================== 内部方法 ====================

    private UserIdentity getIdentity(Long userIdentityId) {
        AssertParam.assertNotNull(userIdentityId, AuthI18nKey.AUTH_IDENTITY_ID_REQUIRED);
        return userIdentityRepository.findById(userIdentityId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_IDENTITY_NOT_FOUND, userIdentityId));
    }

    /**
     * 员工角色只能挂到员工身份上：给顾客身份挂员工角色会让 C 端账号拿到 B 端权限
     */
    private void assertStaffIdentity(UserIdentity identity) {
        if (!identity.isStaff()) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_USER_ROLE_STAFF_ONLY,  identity.getId());
        }
    }

    /**
     * 禁止修改自己的角色：授权是「管理他人」的动作，自己改自己等于绕过权限子集校验。
     * 服务间 / 系统调用（无登录上下文）不受限制。
     */
    private void assertNotSelf(UserIdentity identity) {
        Long currentUserId = UserContextHolder.getUserId();
        if (currentUserId == null) {
            return;
        }
        Integer currentUserType = UserContextHolder.getUserInfo().getUserType();
        if (Objects.equals(currentUserId, identity.getUserId())
                && Objects.equals(currentUserType, identity.getUserType())) {
            throw PermissionException.of(AuthI18nKey.AUTH_ROLE_SELF_MODIFY_FORBIDDEN);
        }
    }

    /**
     * 清理指定用户的权限缓存；存在事务时延迟到提交后，避免回滚后缓存被提前清掉
     */
    private void cleanPermissionCache(Long userId, Integer userType) {
        if (userId == null) {
            return;
        }
        String cacheKey = userId + ":" + userType;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cacheSyncPublisher.publishCacheClean("auth", "permission", cacheKey);
                }
            });
        } else {
            cacheSyncPublisher.publishCacheClean("auth", "permission", cacheKey);
        }
    }
}
