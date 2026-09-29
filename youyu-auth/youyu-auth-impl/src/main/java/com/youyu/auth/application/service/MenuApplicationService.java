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
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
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
    private CacheSyncPublisher cacheSyncPublisher;

    private final Cache<Integer, List<Menu>> menuTreeCache = Caffeine.newBuilder()
            .expireAfterWrite(10, TimeUnit.MINUTES)
            .maximumSize(10)
            .build();

    // ==================== 菜单 CRUD ====================

    @Transactional
    public Long createMenu(Long parentId, String name, String path, String component,
                           String icon, String permissionCode, Integer type, Integer targetUserType,
                           Integer visible, Integer sortOrder, String redirect) {
        Menu menu = new Menu();
        menu.setParentId(parentId != null ? parentId : 0L);
        menu.setName(name);
        menu.setPath(path);
        menu.setComponent(component);
        menu.setIcon(icon);
        menu.setPermissionCode(permissionCode);
        menu.setType(type != null ? type : MenuType.MENU.getValue());
        menu.setTargetUserType(targetUserType != null ? targetUserType : UserType.CUSTOMER.getValue());
        menu.setVisible(visible != null ? visible : 1);
        menu.setStatus(1);
        menu.setSortOrder(sortOrder != null ? sortOrder : 0);
        menu.setRedirect(redirect);
        menu.setCreateTime(LocalDateTime.now());
        menu.setUpdateTime(LocalDateTime.now());
        return menuRepository.save(menu);
    }

    @Transactional
    public void updateMenu(Long menuId, String name, String path, String component,
                          String icon, String permissionCode, Integer targetUserType,
                          Integer visible, Integer sortOrder, String redirect) {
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
        menu.setVisible(visible);
        menu.setSortOrder(sortOrder);
        menu.setRedirect(redirect);

        menuRepository.update(menu);

        // 菜单变更影响所有用户，全量清理各业务服务权限缓存
        publishPermissionCacheCleanAll();
    }

    @Transactional
    public void deleteMenu(Long menuId) {
        Menu menu = menuRepository.findById(menuId)
                .orElseThrow(() -> new IllegalArgumentException("菜单不存在: " + menuId));

        if (menuRepository.hasChildren(menuId)) {
            throw new IllegalStateException("菜单下存在子菜单,无法删除");
        }

        menuRepository.removeById(menuId);

        publishPermissionCacheCleanAll();
    }

    public List<MenuVO> getAllMenus() {
        return getAllMenusByUserType(UserType.STAFF.getValue()).stream()
                .map(MenuConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    // ==================== 角色菜单查询 ====================

    public List<MenuVO> getRoleMenus(Long roleId) {
        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleId(roleId);

        if (CollectionUtils.isEmpty(menuIds)) {
            return Collections.emptyList();
        }

        List<Menu> allMenus = menuRepository.findAllAndOrder();
        List<Menu> roleMenus = allMenus.stream()
                .filter(menu -> menuIds.contains(menu.getId()))
                .collect(Collectors.toList());

        return buildMenuVOTree(roleMenus, 0L);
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

    public List<String> getUserPermissions(Long userId, Integer userType) {
        List<MenuVO> userMenus = getUserMenus(userId, userType);

        if (CollectionUtils.isEmpty(userMenus)) {
            log.debug("用户 {} 没有菜单权限，返回空权限列表", userId);
            return Collections.emptyList();
        }

        List<String> permissions = userMenus.stream()
                .filter(menu -> menu.getPermissionCode() != null && !menu.getPermissionCode().isEmpty())
                .map(MenuVO::getPermissionCode)
                .distinct()
                .collect(Collectors.toList());

        log.debug("用户 {} 的权限码数量: {}", userId, permissions.size());
        return permissions;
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

    private List<Menu> filterMenuTree(List<Menu> menuTree, Set<Long> menuIdSet) {
        if (CollectionUtils.isEmpty(menuTree)) {
            return Collections.emptyList();
        }

        List<Menu> result = new ArrayList<>();
        for (Menu menu : menuTree) {
            List<Menu> filteredChildren = filterMenuTree(menu.getChildren(), menuIdSet);

            if (menuIdSet.contains(menu.getId()) || !filteredChildren.isEmpty()) {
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

    private List<MenuVO> buildMenuVOTree(List<Menu> allMenus, Long parentId) {
        if (CollectionUtils.isEmpty(allMenus)) {
            return Collections.emptyList();
        }
        List<MenuVO> result = new ArrayList<>();
        for (Menu menu : allMenus) {
            if (menu.getParentId().equals(parentId)) {
                MenuVO vo = MenuConverter.INSTANCE.toVO(menu);
                vo.setChildren(buildMenuVOTree(allMenus, menu.getId()));
                result.add(vo);
            }
        }
        return result;
    }
}