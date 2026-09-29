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
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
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
    @Resource
    private CacheSyncPublisher cacheSyncPublisher;

    // ==================== 角色 CRUD ====================

    @Transactional
    public Long createRole(String roleCode, String roleName, String description, Integer userType, Integer sortOrder) {
        if (roleRepository.existsByRoleCode(roleCode)) {
            throw new IllegalArgumentException("角色编码已存在: " + roleCode);
        }

        Role role = new Role();
        role.setRoleCode(roleCode);
        role.setRoleName(roleName);
        role.setDescription(description);
        role.setUserType(userType != null ? userType : UserType.STAFF.getValue());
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
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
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