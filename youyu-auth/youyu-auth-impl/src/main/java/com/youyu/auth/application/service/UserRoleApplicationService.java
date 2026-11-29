package com.youyu.auth.application.service;

import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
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
        for (Long roleId : targetRoleIds) {
            Role role = roleRepository.findById(roleId)
                    .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));
            roleApplicationService.assertAssignable(role);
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

    /**
     * 为用户分配单个角色
     */
    @Transactional
    public void assignRoleToUser(Long userIdentityId, Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));
        roleApplicationService.assertAssignable(role);

        if (userRoleRepository.existsByUserIdentityIdAndRoleId(userIdentityId, roleId)) {
            log.warn("用户 {} 已经拥有角色 {}", userIdentityId, roleId);
            return;
        }

        UserIdentity identity = getIdentity(userIdentityId);
        assertStaffIdentity(identity);
        assertNotSelf(identity);
        userRoleRepository.save(UserRole.create(
                userIdentityId, identity.getUserId(), identity.getUserType(), roleId));

        log.info("为用户 {} 分配角色 {} 成功", userIdentityId, roleId);
        cleanPermissionCache(identity.getUserId(), identity.getUserType());
    }

    /**
     * 撤销用户的单个角色
     */
    @Transactional
    public void revokeRoleFromUser(Long userIdentityId, Long roleId) {
        UserIdentity identity = getIdentity(userIdentityId);
        userRoleRepository.deleteByUserIdentityIdAndRoleId(userIdentityId, roleId);

        log.info("撤销用户 {} 的角色 {} 成功", userIdentityId, roleId);
        cleanPermissionCache(identity.getUserId(), identity.getUserType());
    }

    /**
     * 撤销用户的所有角色
     */
    @Transactional
    public void revokeAllRolesFromUser(Long userIdentityId) {
        UserIdentity identity = getIdentity(userIdentityId);
        userRoleRepository.deleteByUserIdentityId(userIdentityId);

        log.info("撤销用户 {} 的所有角色成功", userIdentityId);
        cleanPermissionCache(identity.getUserId(), identity.getUserType());
    }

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
        return userRoleRepository.findByRoleId(roleId).stream()
                .map(UserRole::getUserIdentityId)
                .collect(Collectors.toList());
    }

    /**
     * 统计角色的用户数量
     */
    public int countUsersByRoleId(Long roleId) {
        return userRoleRepository.countByRoleId(roleId);
    }

    /**
     * 检查用户是否拥有指定角色
     */
    public boolean hasRole(Long userIdentityId, Long roleId) {
        return userRoleRepository.existsByUserIdentityIdAndRoleId(userIdentityId, roleId);
    }

    // ==================== 内部方法 ====================

    private UserIdentity getIdentity(Long userIdentityId) {
        if (userIdentityId == null) {
            throw new IllegalArgumentException("用户身份ID不能为空");
        }
        return userIdentityRepository.findById(userIdentityId)
                .orElseThrow(() -> new IllegalArgumentException("用户身份不存在: " + userIdentityId));
    }

    /**
     * 员工角色只能挂到员工身份上：给顾客身份挂员工角色会让 C 端账号拿到 B 端权限
     */
    private void assertStaffIdentity(UserIdentity identity) {
        if (!identity.isStaff()) {
            throw new IllegalArgumentException("只能给员工身份分配角色: " + identity.getId());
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
            throw new IllegalArgumentException("不能修改自己的角色");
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
