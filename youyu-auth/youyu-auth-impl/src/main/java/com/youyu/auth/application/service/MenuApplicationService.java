package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.auth.application.converter.MenuRequestConverter;
import com.youyu.auth.application.dto.CreateMenuRequest;
import com.youyu.auth.application.dto.UpdateMenuRequest;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.model.Menu;
import com.youyu.auth.domain.model.Role;
import com.youyu.auth.domain.model.UserIdentity;
import com.youyu.auth.domain.model.UserRole;
import com.youyu.auth.domain.repository.MenuRepository;
import com.youyu.auth.domain.repository.MerchantMenuRepository;
import com.youyu.auth.domain.repository.RoleMenuRepository;
import com.youyu.auth.domain.repository.RoleRepository;
import com.youyu.auth.domain.repository.UserIdentityRepository;
import com.youyu.auth.domain.repository.UserRoleRepository;
import com.youyu.auth.interfaces.converter.MenuConverter;
import com.youyu.auth.interfaces.vo.MenuVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.util.CollectionUtil;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.common.context.UserType;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.i18n.AssertBusiness;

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
    private MerchantMenuRepository merchantMenuRepository;
    @Resource
    private RoleRepository roleRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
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
    public Long createMenu(CreateMenuRequest request) {
        Menu menu = Menu.create(MenuRequestConverter.INSTANCE.toCreateCmd(request));
        Long menuId = menuRepository.save(menu);

        // 菜单树是本地缓存，新增后必须失效，否则最长 10 分钟看不到新菜单
        menuTreeCache.invalidateAll();
        publishPermissionCacheCleanAll();
        publishAudit("创建菜单", Map.of("menuId", menuId,
                "permissionCode", menu.getPermissionCode() == null ? "" : menu.getPermissionCode()));
        return menuId;
    }

    @Transactional
    public void updateMenu(Long menuId, UpdateMenuRequest request) {
        Menu menu = menuRepository.findById(menuId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_MENU_NOT_FOUND, menuId));

        menu.updateInfo(MenuRequestConverter.INSTANCE.toUpdateCmd(request));
        menuRepository.update(menu);

        // 菜单树是本地缓存，改完不失效会拿旧的 path/status 继续服务
        menuTreeCache.invalidateAll();
        // 菜单变更影响所有用户，全量清理各业务服务权限缓存
        publishPermissionCacheCleanAll();
        publishAudit("更新菜单", Map.of("menuId", menuId,
                "permissionCode", menu.getPermissionCode() == null ? "" : menu.getPermissionCode()));
    }

    @Transactional
    public void deleteMenu(Long menuId) {
        Menu menu = menuRepository.findById(menuId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_MENU_NOT_FOUND, menuId));

        if (menuRepository.hasChildren(menuId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_MENU_HAS_CHILDREN);
        }

        menuRepository.removeById(menuId);

        // 关联行没有外键，必须手动摘：角色菜单决定谁能看到它，商户上限决定哪家店能用它。
        // 不清就会留下指向已删菜单的悬空行，查询侧看不见但会一直攒着
        int roleLinks = roleMenuRepository.deleteByMenuId(menuId);
        int merchantLinks = merchantMenuRepository.deleteByMenuId(menuId);
        log.info("删除菜单及其关联，menuId: {}, 角色关联 {} 行, 商户上限 {} 行", menuId, roleLinks, merchantLinks);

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
        // 归属校验：角色是按 ID 直接传进来的，不校验就能读别家商户的角色配置
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
        Long currentMerchantId = UserContextHolder.getMerchantId();
        if (currentMerchantId != null && !role.belongsTo(currentMerchantId)) {
            throw PermissionException.of(AuthI18nKey.AUTH_ROLE_VIEW_OTHER_MERCHANT, role.getRoleCode());
        }

        List<Long> menuIds = roleMenuRepository.findMenuIdsByRoleId(roleId);

        if (CollectionUtils.isEmpty(menuIds)) {
            return Collections.emptyList();
        }

        return menuRepository.findAllAndOrder().stream()
                .filter(menu -> menuIds.contains(menu.getId()))
                .map(MenuConverter.INSTANCE::toVOFlat)
                .collect(Collectors.toList());
    }

    /**
     * 角色分配弹窗用的菜单全集
     * <p>
     * 商户视角只返回「本商户可用菜单」：平台给这家店减了功能之后，
     * 商户在角色编辑页不应该还能看见并勾回那些菜单。
     * 平台视角（{@code merchantId == 0}）返回全量，菜单管理页也复用本接口。
     */
    public List<MenuVO> getAllMenusForAssignment() {
        List<Menu> menus = menuRepository.listAll();
        Long merchantId = UserContextHolder.getMerchantId();
        if (merchantId != null && merchantId != 0L) {
            Set<Long> cap = new HashSet<>(merchantMenuRepository.findMenuIdsByMerchantId(merchantId));
            // 连带祖先目录：平台在「功能权限」里取消目录后，上限里可能只剩子菜单，
            // 不补父节点的话这些子菜单会在线性列表里变成根节点，树形结构错乱
            Set<Long> visible = withAncestors(cap, menus);
            menus = menus.stream().filter(menu -> visible.contains(menu.getId())).toList();
        }
        return menus.stream()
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

        // 商户功能上限：角色菜单 ∩ 本商户可用菜单（平台员工 / 顾客不参与）
        Set<Long> menuIdSet = merchantCappedMenuIds(userId, userType, menuIds);
        if (menuIdSet.isEmpty()) {
            log.info("用户 {} 的菜单全部超出商户可用范围，返回空菜单列表", userId);
            return Collections.emptyList();
        }

        List<Menu> allMenusTree = getAllMenusByUserType(userType);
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

        // 商户功能上限：角色菜单 ∩ 本商户可用菜单（平台员工 / 顾客不参与）
        Set<Long> grantedMenuIds = merchantCappedMenuIds(userId, userType, menuIds);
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

    /**
     * 商户功能上限：角色菜单与「本商户可用菜单」取交集
     * <p>
     * 平台员工（{@code merchantId == 0}）与 C 端顾客（{@code merchantId == null}）不参与限制。
     * 商户员工一律 fail closed：上限表没有记录就等于没有任何菜单，
     * 不能因为配置缺失而退化成「全开放」。
     *
     * @param userId      业务用户ID（员工=employeeId）
     * @param userType    用户类型
     * @param roleMenuIds 角色关联的菜单ID
     * @return 实际生效的菜单ID集合
     */
    private Set<Long> merchantCappedMenuIds(Long userId, Integer userType, List<Long> roleMenuIds) {
        Set<Long> granted = new HashSet<>(roleMenuIds);
        if (!UserType.STAFF.getValue().equals(userType)) {
            return granted;
        }
        // 员工一定有一条带 merchant_id 的身份：0=平台，正整数=商户。
        // 查不到身份或 merchant_id 为空说明上下文与库不一致，宁可返回空也不放行，
        // 否则「配置缺失」会退化成「不受上限限制」。
        UserIdentity identity = userIdentityRepository.findByUserIdAndType(userId, userType).orElse(null);
        if (identity == null || identity.getMerchantId() == null) {
            log.warn("员工身份或商户归属缺失，按无菜单处理，userId: {}, userType: {}", userId, userType);
            return Collections.emptySet();
        }
        if (identity.getMerchantId() == 0L) {
            return granted;
        }
        granted.retainAll(new HashSet<>(
                merchantMenuRepository.findMenuIdsByMerchantId(identity.getMerchantId())));
        return granted;
    }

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

    /**
     * 菜单ID集合 + 它们的全部祖先目录
     * <p>
     * 只用于「商户可见菜单」的呈现：目录本身没有权限码，补上父节点不会多给任何能力，
     * 但少了它，子菜单在平铺列表里就没有父节点可挂。
     */
    private Set<Long> withAncestors(Set<Long> menuIds, List<Menu> allMenus) {
        Map<Long, Long> parentOf = new HashMap<>();
        for (Menu menu : allMenus) {
            parentOf.put(menu.getId(), menu.getParentId() == null ? 0L : menu.getParentId());
        }
        Set<Long> result = new HashSet<>(menuIds);
        for (Long menuId : menuIds) {
            Long parentId = parentOf.get(menuId);
            while (parentId != null && parentId != 0L && result.add(parentId)) {
                parentId = parentOf.get(parentId);
            }
        }
        return result;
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
