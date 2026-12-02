package com.youyu.auth.application.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.auth.api.model.MenuType;
import com.youyu.auth.domain.model.Menu;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.MenuRepository;
import com.youyu.auth.domain.repository.RoleMenuRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.interfaces.converter.MenuConverter;
import com.youyu.auth.interfaces.vo.MenuVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.util.CollectionUtil;
import com.youyu.common.enums.RoleScope;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.common.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 菜单管理应用服务
 * <p>
 * 负责菜单 CRUD、菜单树构建、用户菜单/权限查询。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Slf4j
@Service
public class MenuApplicationService {

    @Resource
    private MenuRepository menuRepository;
    @Resource
    private RoleMenuRepository roleMenuRepository;
    @Resource
    private UserRoleRepository userRoleRepository;
    @Resource
    private OperLogPublisher operLogPublisher;
    // @Lazy 断环：本服务被 AuthPermissionInternalController（进程内 AuthFeignClient）反向依赖，
    // 而切面初始化链 PermissionCheckAspect → AuthServiceClient → 该 Controller 会回指本服务；
    // 若此处即时注入 CacheSyncPublisher，创建链会经 AOP 初始化回到本服务，构成循环依赖
    @Resource
    @Lazy
    private CacheSyncPublisher cacheSyncPublisher;

    private final Cache<Integer, List<Menu>> menuTreeCache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(10)
            .build();

    // ==================== 菜单 CRUD ====================

    @Transactional
    public Long createMenu(Long parentId, String name, String path, String component,
                           String icon, String permissionCode, Integer type, Integer targetUserType,
                           Integer scope, Integer visible, Integer sortOrder, String redirect) {
        Menu menu = new Menu();
        menu.setParentId(parentId != null ? parentId : 0L);
        menu.setName(name);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setIcon(icon);
        menu.setPermissionCode(permissionCode);
        menu.setType(type != null ? type : MenuType.MENU.getValue());
        menu.setTargetUserType(targetUserType != null ? targetUserType : UserType.CUSTOMER.getValue());
        menu.setScope(scope != null ? scope : RoleScope.COMMON.getValue());
        menu.setVisible(visible != null ? visible : 1);
        menu.setStatus(1);
        menu.setSortOrder(sortOrder != null ? sortOrder : 0);
        menu.setRedirect(redirect);
        menu.setCreateTime(LocalDateTime.now());
        menu.setUpdateTime(LocalDateTime.now());
        Long menuId = menuRepository.save(menu);

        // 菜单树是本地缓存，新增后必须失效，否则最长 10 分钟看不到新菜单
        menuTreeCache.invalidateAll();
        publishPermissionCacheCleanAll();
        publishAudit("创建菜单", Map.of("menuId", menuId,
                "permissionCode", permissionCode == null ? "" : permissionCode));
        return menuId;
    }

    @Transactional
    public void updateMenu(Long menuId, String name, String path, String component,
                          String icon, String permissionCode, Integer targetUserType, Integer scope,
                          Integer visible, Integer status, Integer sortOrder, String redirect) {
        Menu menu = menuRepository.findById(menuId)
                .orElseThrow(() -> new IllegalArgumentException("菜单不存在: " + menuId));

        menu.setName(name);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setIcon(icon);
        menu.setPermissionCode(permissionCode);
        if (targetUserType != null) {
            menu.setTargetUserType(targetUserType);
        }
        if (scope != null) {
            menu.setScope(scope);
        }
        if (visible != null) {
            menu.setVisible(visible);
        }
        if (status != null) {
            menu.setStatus(status);
        }
        if (sortOrder != null) {
            menu.setSortOrder(sortOrder);
        }
        menu.setRedirect(redirect);

        menuRepository.update(menu);

        // 菜单树是本地缓存，改完不失效会拿旧的 path/status 继续服务
        menuTreeCache.invalidateAll();
        // 菜单变更影响所有用户，全量清理各业务服务权限缓存
        publishPermissionCacheCleanAll();
        publishAudit("更新菜单", Map.of("menuId", menuId,
                "permissionCode", permissionCode == null ? "" : permissionCode));
    }

    @Transactional
    public void deleteMenu(Long menuId) {
        Menu menu = menuRepository.findById(menuId)
                .orElseThrow(() -> new IllegalArgumentException("菜单不存在: " + menuId));

        if (menuRepository.hasChildren(menuId)) {
            throw new IllegalStateException("菜单下存在子菜单,无法删除");
        }

        menuRepository.removeById(menuId);

        menuTreeCache.invalidateAll();
        publishPermissionCacheCleanAll();
        publishAudit("删除菜单", Map.of("menuId", menuId));
    }

    public List<MenuVO> getAllMenus() {
        return getAllMenusByUserType(UserType.STAFF.getValue()).stream()
                .map(MenuConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    // ==================== 角色菜单查询 ====================

    /**
     * 查询角色已关联的菜单（平铺，不建树）
     * <p>
     * 调用方只需要勾选态的 id 集合。返回树的话，父节点未勾选的子节点会在建树时被丢掉，
     * 下次保存又会把这些权限覆盖没。
     */
    public List<MenuVO> getRoleMenus(Long roleId) {
        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleId(roleId);

        if (CollectionUtils.isEmpty(menuIds)) {
            return Collections.emptyList();
        }

        return menuRepository.findAllAndOrder().stream()
                .filter(menu -> menuIds.contains(menu.getId()))
                .map(MenuConverter.INSTANCE::toVOFlat)
                .collect(Collectors.toList());
    }

    public List<MenuVO> getAllMenusForAssignment() {
        return menuRepository.listAll().stream()
                .map(MenuConverter.INSTANCE::toVOFlat)
                .collect(Collectors.toList());
    }

    // ==================== 用户菜单与权限 ====================

    public List<MenuVO> getUserMenus(Long userId, Integer userType) {
        List<UserRole> userRoles = userRoleRepository.findByUserIdAndType(userId, userType);

        if (userRoles.isEmpty()) {
            log.warn("用户 {} 没有分配角色，返回空菜单列表", userId);
            return Collections.emptyList();
        }

        List<Long> roleIds = CollectionUtil.toList(userRoles, UserRole::getRoleId);
        log.debug("用户 {} 分配了 {} 个角色", userId, roleIds.size());

        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleIds(roleIds);

        if (CollectionUtils.isEmpty(menuIds)) {
            log.warn("用户 {} 的角色没有关联任何菜单，返回空菜单列表", userId);
            return Collections.emptyList();
        }

        List<Menu> allMenusTree = getAllMenusByUserType(userType);
        Set<Long> menuIdSet = new HashSet<>(menuIds);
        List<Menu> filtered = filterMenuTree(allMenusTree, menuIdSet);
        return filtered.stream().map(MenuConverter.INSTANCE::toVO).collect(Collectors.toList());
    }

    /**
     * 查询用户的权限码集合
     * <p>
     * 直接按「角色关联的菜单」收集，<b>不看 {@code visible}</b>：
     * {@code visible} 只决定入口是否出现在侧边栏，不决定能力是否可用。
     * 之前基于 {@link #getUserMenus} 的可见菜单树递归收集，会让
     * {@code visible=0} 的页面菜单（如「商户管理」「库存流水」）连同其下的按钮权限
     * （{@code merchant:view}、{@code stockflow:view}）一起消失，形成
     * 「菜单被隐藏 = 权限被收回」的隐式副作用。
     * <p>
     * {@code status=0} 仍然生效：停用菜单上的权限码不予下发。
     */
    public List<String> getUserPermissions(Long userId, Integer userType) {
        List<UserRole> userRoles = userRoleRepository.findByUserIdAndType(userId, userType);

        if (userRoles.isEmpty()) {
            log.warn("用户 {} 没有分配角色，返回空权限列表", userId);
            return Collections.emptyList();
        }

        List<Long> roleIds = CollectionUtil.toList(userRoles, UserRole::getRoleId);
        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleIds(roleIds);

        if (CollectionUtils.isEmpty(menuIds)) {
            log.warn("用户 {} 的角色没有关联任何菜单，返回空权限列表", userId);
            return Collections.emptyList();
        }

        Set<Long> grantedMenuIds = new HashSet<>(menuIds);
        Set<String> permissions = new LinkedHashSet<>();
        for (Menu menu : menuRepository.listAll()) {
            if (!grantedMenuIds.contains(menu.getId())) {
                continue;
            }
            if (menu.getStatus() != null && menu.getStatus() != 1) {
                continue;
            }
            if (menu.getTargetUserType() != null && !menu.getTargetUserType().equals(userType)) {
                continue;
            }
            if (menu.getPermissionCode() != null && !menu.getPermissionCode().isEmpty()) {
                permissions.add(menu.getPermissionCode());
            }
        }

        log.debug("用户 {} 的权限码数量: {}", userId, permissions.size());
        return new ArrayList<>(permissions);
    }

    // ==================== 内部方法 ====================

    List<Menu> getAllMenusByUserType(Integer userType) {
        List<Menu> cachedMenus = menuTreeCache.getIfPresent(userType);
        if (cachedMenus != null) {
            log.debug("菜单树缓存命中，userType: {}", userType);
            return cachedMenus;
        }

        log.debug("菜单树缓存未命中，从数据库查询，userType: {}", userType);
        List<Menu> allMenus = menuRepository.findByTargetUserType(userType);
        List<Menu> menuTree = buildMenuTree(allMenus, 0L);

        menuTreeCache.put(userType, menuTree);
        return menuTree;
    }

    private void publishPermissionCacheCleanAll() {
        cacheSyncPublisher.publishCacheClean("auth", "permission", "");
    }

    private void publishAudit(String operation, Object params) {
        operLogPublisher.publish(OperLogMessage.builder()
                .module("auth")
                .operation(operation)
                .params(OperLogParams.of(params))
                .build());
    }

    private List<Menu> filterMenuTree(List<Menu> menuTree, Set<Long> menuIdSet) {
        if (CollectionUtils.isEmpty(menuTree)) {
            return Collections.emptyList();
        }

        List<Menu> result = new ArrayList<>();
        for (Menu menu : menuTree) {
            List<Menu> filteredChildren = filterMenuTree(menu.getChildren(), menuIdSet);

            // 查询层已过滤停用菜单，这里再兜一次，避免后续改查询时把停用菜单带进用户权限码
            boolean enabled = menu.getStatus() == null || menu.getStatus() == 1;
            if (enabled && (menuIdSet.contains(menu.getId()) || !filteredChildren.isEmpty())) {
                Menu newMenu = menu.shallowCopy();
                newMenu.setChildren(filteredChildren);
                result.add(newMenu);
            }
        }
        return result;
    }

    private List<Menu> buildMenuTree(List<Menu> allMenus, Long parentId) {
        if (CollectionUtils.isEmpty(allMenus)) {
            return Collections.emptyList();
        }

        List<Menu> result = new ArrayList<>();
        for (Menu menu : allMenus) {
            if (menu.getParentId().equals(parentId)) {
                List<Menu> children = buildMenuTree(allMenus, menu.getId());
                menu.setChildren(children);
                result.add(menu);
            }
        }
        return result;
    }
}
