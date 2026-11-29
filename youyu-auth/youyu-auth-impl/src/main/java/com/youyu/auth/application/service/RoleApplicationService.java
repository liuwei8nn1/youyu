package com.youyu.auth.application.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.youyu.auth.domain.model.Menu;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.MenuRepository;
import com.youyu.auth.domain.repository.RoleMenuRepository;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.infrastructure.persistence.entity.RoleDO;
import com.youyu.auth.interfaces.converter.RoleConverter;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

    /**
     * 商户主账号角色编码：只能由商户开通过程产生，不允许通过授权接口分配。
     * 否则商户管理员可以把 owner 角色授给自己/他人，等价于拿到商户全部权限。
     */
    private static final String MERCHANT_OWNER_ROLE_CODE = "MERCHANT_OWNER";

    @Resource
    private RoleRepository roleRepository;
    @Resource
    private RoleMenuRepository roleMenuRepository;
    @Resource
    private UserRoleRepository userRoleRepository;
    @Resource
    private MenuRepository menuRepository;
    @Resource
    private OperLogPublisher operLogPublisher;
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
        boolean merchantStaff = UserContextHolder.isMerchantScoped();
        Integer resolvedScope = scope != null ? scope
                : (merchantStaff ? RoleScope.MERCHANT.getValue() : RoleScope.PLATFORM.getValue());
        if (merchantStaff && RoleScope.PLATFORM.getValue().equals(resolvedScope)) {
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
        Long roleId = roleRepository.save(role);

        Map<String, Object> auditParams = new LinkedHashMap<>();
        auditParams.put("roleId", roleId);
        auditParams.put("roleCode", roleCode);
        auditParams.put("scope", resolvedScope);
        publishAudit("创建角色", auditParams);
        return roleId;
    }

    @Transactional
    public void updateRole(Long roleId, String roleName, String description, Integer userType, Integer sortOrder) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));
        assertOperable(role);
        role.updateInfo(roleName, description, userType, sortOrder);
        roleRepository.update(role);

        publishAudit("更新角色", Map.of("roleId", roleId, "roleCode", role.getRoleCode()));
    }

    @Transactional
    public void deleteRole(Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> new IllegalArgumentException("角色不存在: " + roleId));
        assertOperable(role);

        if (roleRepository.isUsedByUsers(roleId)) {
            throw new IllegalStateException("角色已被用户使用,无法删除");
        }

        roleRepository.removeById(roleId);
        publishAudit("删除角色", Map.of("roleId", roleId, "roleCode", role.getRoleCode()));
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
        return roleRepository.listAll().stream()
                .filter(this::canAssign)
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    /**
     * 校验角色是否可分配给目标用户（防越权）
     * <p>
     * 除了既有的「员工角色 / 商户不能分配平台角色」两条，还强制：
     * <ul>
     *   <li>商户主账号角色不能通过授权接口分配，只能由商户开通流程产生</li>
     *   <li>登录用户只能分配权限集是自己权限集子集的角色，防止平台运营把自己提升为平台超管</li>
     * </ul>
     *
     * @param role 目标角色
     */
    public void assertAssignable(Role role) {
        role.validateActive();
        if (!Objects.equals(UserType.STAFF.getValue(), role.getUserType())) {
            throw new IllegalArgumentException("不能给员工分配非员工角色: " + role.getRoleCode());
        }
        if (UserContextHolder.isMerchantScoped()
                && !RoleScope.merchantAssignable().contains(role.getScope())) {
            throw new IllegalArgumentException("商户不能分配平台角色: " + role.getRoleCode());
        }
        if (UserContextHolder.isLogin()
                && MERCHANT_OWNER_ROLE_CODE.equals(role.getRoleCode())) {
            throw new IllegalArgumentException("商户主账号角色只能由商户开通过程分配");
        }
        Set<String> callerPermissions = currentPermissionCodesOrNull();
        if (callerPermissions != null) {
            Set<String> missing = new HashSet<>(permissionCodesOfRole(role));
            missing.removeAll(callerPermissions);
            if (!missing.isEmpty()) {
                throw new IllegalArgumentException("不能分配超出自身权限的角色: "
                        + role.getRoleCode() + "，缺少权限: " + missing);
            }
        }
    }

    /**
     * 当前调用者是否可以分配该角色（列表过滤用，不抛异常）
     */
    private boolean canAssign(Role role) {
        try {
            assertAssignable(role);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * 当前登录者的权限码集合；未登录（服务间 / 系统调用）返回 {@code null}，表示不做子集限制。
     */
    private Set<String> currentPermissionCodesOrNull() {
        if (!UserContextHolder.isLogin()) {
            return null;
        }
        Long userId = UserContextHolder.getUserId();
        Integer userType = UserContextHolder.getUserInfo().getUserType();
        if (userId == null || userType == null) {
            return Collections.emptySet();
        }
        List<Long> roleIds = userRoleRepository.findByUserIdAndType(userId, userType).stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toList());
        if (roleIds.isEmpty()) {
            return Collections.emptySet();
        }
        return permissionCodesOfMenus(
                new HashSet<>(roleMenuRepository.findMenuIdsByRoleIds(roleIds)), userType);
    }

    /**
     * 目标角色当前拥有的权限码集合
     */
    private Set<String> permissionCodesOfRole(Role role) {
        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleId(role.getId());
        if (CollectionUtils.isEmpty(menuIds)) {
            return Collections.emptySet();
        }
        return permissionCodesOfMenus(new HashSet<>(menuIds), role.getUserType());
    }

    private Set<String> permissionCodesOfMenus(Set<Long> menuIds, Integer userType) {
        if (menuIds.isEmpty()) {
            return Collections.emptySet();
        }
        return menuRepository.listAll().stream()
                .filter(menu -> menuIds.contains(menu.getId()))
                .filter(menu -> menu.getStatus() == null || menu.getStatus() == 1)
                .filter(menu -> userType == null || menu.getTargetUserType() == null
                        || menu.getTargetUserType().equals(userType))
                .map(Menu::getPermissionCode)
                .filter(code -> code != null && !code.isBlank())
                .collect(Collectors.toSet());
    }

    /**
     * 当前调用者可见的角色范围
     */
    private boolean isVisibleToCurrentUser(Integer scope) {
        if (!UserContextHolder.isMerchantScoped()) {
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
        // 商户只能操作本作用域角色，平台角色归平台管
        assertOperable(role);

        List<Long> targetMenuIds = menuIds == null ? Collections.emptyList()
                : menuIds.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());

        // 菜单必须真实存在，避免 role_menu 里出现悬空 ID
        Set<Long> existingMenuIds = menuRepository.listAll().stream()
                .map(Menu::getId)
                .collect(Collectors.toSet());
        List<Long> unknownMenuIds = targetMenuIds.stream()
                .filter(id -> !existingMenuIds.contains(id))
                .collect(Collectors.toList());
        if (!unknownMenuIds.isEmpty()) {
            throw new IllegalArgumentException("菜单不存在: " + unknownMenuIds);
        }

        // 不允许授予自己未拥有的权限：否则平台运营可以给自己的角色勾上 role:delete / menu:* 完成提权
        Set<String> callerPermissions = currentPermissionCodesOrNull();
        if (callerPermissions != null) {
            Set<String> granting = permissionCodesOfMenus(new HashSet<>(targetMenuIds), role.getUserType());
            granting.removeAll(callerPermissions);
            if (!granting.isEmpty()) {
                throw new IllegalArgumentException("不能授予自己未拥有的菜单权限: " + granting);
            }
        }

        roleMenuRepository.deleteByRoleId(roleId);

        if (!targetMenuIds.isEmpty()) {
            roleMenuRepository.batchInsert(roleId, targetMenuIds);
        }

        log.info("为角色 {} 分配菜单完成，菜单数量: {}", roleId, targetMenuIds.size());
        publishAudit("分配角色菜单", Map.of("roleId", roleId,
                "roleCode", role.getRoleCode(), "menuCount", targetMenuIds.size()));

        publishPermissionCacheClean(roleId);
    }

    /**
     * 商户员工只能操作「商户角色 / 通用角色」，防止按 ID 直接改/删平台角色。
     */
    private void assertOperable(Role role) {
        if (UserContextHolder.isMerchantScoped()
                && !RoleScope.merchantAssignable().contains(role.getScope())) {
            throw new IllegalArgumentException("商户不能操作平台角色: " + role.getRoleCode());
        }
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("auth")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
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
