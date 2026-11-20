package com.youyu.auth.application.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.RoleMenuRepository;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.infrastructure.persistence.entity.RoleDO;
import com.youyu.auth.interfaces.converter.RoleConverter;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.common.enums.RoleScope;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 角色管理应用服务
 * <p>
 * 负责角色 CRUD 以及角色-菜单分配的业务编排。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Slf4j
@Service
public class RoleApplicationService {

    @Resource
    private RoleRepository roleRepository;
    @Resource
    private RoleMenuRepository roleMenuRepository;
    @Resource
    private UserRoleRepository userRoleRepository;
    // @Lazy 断环：与 MenuApplicationService 同理，避免经 AOP 初始化链构成循环依赖
    @Resource
    @Lazy
    private CacheSyncPublisher cacheSyncPublisher;

    // ==================== 角色 CRUD ====================

    @Transactional
    public Long createRole(String roleCode, String roleName, String description,
                           Integer userType, Integer scope, Integer sortOrder) {
        if (roleRepository.existsByRoleCode(roleCode)) {
            throw new IllegalArgumentException("角色编码已存在: " + roleCode);
        }

        // 先解析默认作用域，再做越权校验：商户不传 scope 时按商户角色处理，
        // 若默认成 PLATFORM 再校验会把正常请求误杀（也堵住了传 null 绕过校验建平台角色的口子）
        Long merchantId = UserContextHolder.getMerchantId();
        Integer resolvedScope = scope != null ? scope
                : (merchantId != null ? RoleScope.MERCHANT.getValue() : RoleScope.PLATFORM.getValue());
        if (merchantId != null && RoleScope.PLATFORM.getValue().equals(resolvedScope)) {
            throw new IllegalArgumentException("商户不能创建平台角色");
        }

        Role role = new Role();
        role.setRoleCode(roleCode);
        role.setRoleName(roleName);
        role.setDescription(description);
        role.setUserType(userType != null ? userType : UserType.STAFF.getValue());
        role.setScope(resolvedScope);
        role.setStatus(1);
        role.setSortOrder(sortOrder != null ? sortOrder : 0);
        role.setCreateTime(LocalDateTime.now());
        role.setUpdateTime(LocalDateTime.now());
        return roleRepository.save(role);
    }

    @Transactional
    public void updateRole(Long roleId, String roleName, String description, Integer userType, Integer sortOrder) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));
        role.updateInfo(roleName, description, userType, sortOrder);
        roleRepository.update(role);
    }

    @Transactional
    public void deleteRole(Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));

        if (roleRepository.isUsedByUsers(roleId)) {
            throw new IllegalStateException("角色已被用户使用,无法删除");
        }

        roleRepository.removeById(roleId);
    }

    public List<RoleVO> getAllRoles() {
        return roleRepository.listAll().stream()
                .filter(role -> isVisibleToCurrentUser(role.getScope()))
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    /**
     * 查询当前调用者可分配的角色
     * <p>
     * 平台员工可分配全部角色；商户员工只能分配「商户角色 / 通用角色」，
     * 且只能是员工类型的角色。
     */
    public List<RoleVO> getAssignableRoles() {
        Long merchantId = UserContextHolder.getMerchantId();
        return roleRepository.listAll().stream()
                .filter(role -> Integer.valueOf(1).equals(role.getStatus()))
                .filter(role -> Objects.equals(UserType.STAFF.getValue(), role.getUserType()))
                .filter(role -> merchantId == null
                        ? true
                        : RoleScope.merchantAssignable().contains(role.getScope()))
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    /**
     * 校验角色是否可分配给目标用户（防越权）
     *
     * @param role 目标角色
     */
    public void assertAssignable(Role role) {
        role.validateActive();
        if (!Objects.equals(UserType.STAFF.getValue(), role.getUserType())) {
            throw new IllegalArgumentException("不能给员工分配非员工角色: " + role.getRoleCode());
        }
        if (UserContextHolder.getMerchantId() != null
                && !RoleScope.merchantAssignable().contains(role.getScope())) {
            throw new IllegalArgumentException("商户不能分配平台角色: " + role.getRoleCode());
        }
    }

    /**
     * 当前调用者可见的角色范围
     */
    private boolean isVisibleToCurrentUser(Integer scope) {
        if (UserContextHolder.getMerchantId() == null) {
            return true;
        }
        return RoleScope.merchantAssignable().contains(scope);
    }

    public List<RoleVO> getRolesByUserType(Integer userType) {
        return roleRepository.findByUserType(userType).stream()
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    public Page<RoleVO> getRolesPage(Page<RoleDO> page, Integer userType) {
        Page<Role> rolePage = roleRepository.findPage(page, userType);
        Page<RoleVO> result = new Page<>(rolePage.getCurrent(), rolePage.getSize(), rolePage.getTotal());
        result.setRecords(rolePage.getRecords().stream().map(RoleConverter.INSTANCE::toVO).collect(Collectors.toList()));
        return result;
    }

    // ==================== 角色-菜单分配 ====================

    @Transactional
    public void assignMenusToRole(Long roleId, List<Long> menuIds) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));

        roleMenuRepository.deleteByRoleId(roleId);

        if (menuIds != null && !menuIds.isEmpty()) {
            roleMenuRepository.batchInsert(roleId, menuIds);
        }

        log.info("为角色 {} 分配菜单完成，菜单数量: {}", roleId, menuIds != null ? menuIds.size() : 0);

        publishPermissionCacheClean(roleId);
    }

    /**
     * 发布权限缓存清理消息：精确清理指定角色关联用户的权限缓存
     */
    private void publishPermissionCacheClean(Long roleId) {
        List<UserRole> roleUsers = userRoleRepository.findByRoleId(roleId);
        if (CollectionUtils.isEmpty(roleUsers)) {
            return;
        }
        for (UserRole roleUser : roleUsers) {
            cacheSyncPublisher.publishCacheClean("auth", "permission", roleUser.getUserId() + ":" + roleUser.getUserType());
        }
        log.info("发布权限缓存清理消息：角色 {} 关联用户 {} 个", roleId, roleUsers.size());
    }
}
