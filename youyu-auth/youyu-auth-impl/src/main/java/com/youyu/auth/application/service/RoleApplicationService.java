package com.youyu.auth.application.service;

import com.youyu.common.exception.GenericErrorCode;
import com.youyu.auth.application.converter.RoleRequestConverter;
import com.youyu.auth.application.dto.CreateRoleRequest;
import com.youyu.auth.application.dto.UpdateRoleRequest;
import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.auth.domain.command.CreateRoleCmd;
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
import com.youyu.auth.interfaces.converter.RoleConverter;
import com.youyu.auth.interfaces.vo.RoleVO;
import com.youyu.basics.api.operlog.dto.OperLogMessage;
import com.youyu.basics.sdk.operlog.OperLogParams;
import com.youyu.basics.sdk.operlog.OperLogPublisher;
import com.youyu.common.context.UserType;
import com.youyu.common.enums.RoleScope;
import com.youyu.framework.cache.sync.core.CacheSyncPublisher;
import com.youyu.framework.context.UserContextHolder;
import com.youyu.framework.datasource.mybatis.MerchantScoped;
import com.youyu.framework.datasource.mybatis.Page;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import com.youyu.common.exception.BusinessFaultException;
import com.youyu.common.exception.ClientFaultException;
import com.youyu.common.exception.PermissionException;
import com.youyu.common.exception.YouyuException;
import com.youyu.common.i18n.AssertParam;
import com.youyu.common.i18n.AssertBusiness;

/**
 * 角色管理应用服务
 * <p>
 * <b>归属模型</b>：角色属于某个商户（{@code merchant_id}，{@code 0} 为平台），
 * 不是「平台角色 / 商户角色 / 通用角色」这种枚举式作用域。于是越权判据只有一条：
 * <blockquote>角色归属必须等于目标用户归属</blockquote>
 * 不再依赖「调用者是不是商户」，平台管理员也无法把自己的角色授给商户员工。
 * <p>
 * 没有「通用角色」：商户想复用平台的角色模板就复制一条自己的，规则不留例外。
 *
 * @author LiuWei
 * @since 2026/9/29
 */
@Slf4j
@Service
public class RoleApplicationService {

    /** 商户主账号角色编码：只能由商户开通过程产生，不允许通过授权接口分配 */
    private static final String MERCHANT_OWNER_ROLE_CODE = "MERCHANT_OWNER";

    /** 商户管理员角色编码（开通时按模板创建） */
    private static final String MERCHANT_ADMIN_ROLE_CODE = "MERCHANT_ADMIN";

    /** 商户普通员工角色编码（开通时按模板创建，预置一线只读菜单） */
    private static final String MERCHANT_STAFF_ROLE_CODE = "MERCHANT_STAFF";

    /**
     * 商户员工的默认菜单路径：商品中心 / 商品管理 / 交易中心 / 订单管理
     * <p>
     * 用路径而不是菜单 ID，避免种子数据调整后白名单失效。
     */
    private static final Set<String> STAFF_DEFAULT_PATHS = Set.of(
            "/goods", "/goods/product", "/trade", "/trade/order");

    /**
     * 商户员工的默认按钮：查看商品 / 查看订单 / 发货
     */
    private static final Set<String> STAFF_DEFAULT_CODES = Set.of(
            "product:view", "order:view", "order:ship");

    /**
     * 保留的角色编码：由开通流程 / 种子数据产生，不允许通过创建接口占用
     * <p>
     * 尤其 {@code MERCHANT_OWNER}：它被 {@code assertAssignable} 无条件拦截，商户手工建一个同名角色
     * 会得到一个永远分配不出去的空壳，纯属埋坑。
     */
    private static final Set<String> RESERVED_ROLE_CODES = Set.of(
            MERCHANT_OWNER_ROLE_CODE, MERCHANT_ADMIN_ROLE_CODE, MERCHANT_STAFF_ROLE_CODE,
            "PLATFORM_ADMIN", "PLATFORM_OPERATOR", "CUSTOMER_USER");

    @Resource
    private RoleRepository roleRepository;
    @Resource
    private RoleMenuRepository roleMenuRepository;
    @Resource
    private UserRoleRepository userRoleRepository;
    @Resource
    private UserIdentityRepository userIdentityRepository;
    @Resource
    private MerchantMenuRepository merchantMenuRepository;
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
    public Long createRole(CreateRoleRequest request) {
        CreateRoleCmd cmd = RoleRequestConverter.INSTANCE.toCreateCmd(request);
        Long merchantId = currentMerchantIdOrThrow();

        // 商户只能建本店的员工角色：顾客角色归属平台（merchant_id=0），
        // 挂到商户名下既分配不出去（assertAssignable 要求 STAFF），又会绕过商户功能上限
        if (merchantId != MerchantScoped.PLATFORM_MERCHANT_ID
                && !Objects.equals(UserType.STAFF.getValue(), cmd.userType())) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_MERCHANT_STAFF_ONLY);
        }

        if (roleRepository.existsByRoleCode(merchantId, cmd.roleCode())) {
            throw ClientFaultException.withKey(GenericErrorCode.PARAM_ALREADY_EXISTS, AuthI18nKey.AUTH_ROLE_CODE_EXISTS,  cmd.roleCode());
        }
        if (RESERVED_ROLE_CODES.contains(cmd.roleCode())) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_CODE_RESERVED,  cmd.roleCode());
        }

        Role role = Role.create(cmd, merchantId);
        Long roleId = roleRepository.save(role);

        Map<String, Object> auditParams = new LinkedHashMap<>();
        auditParams.put("roleId", roleId);
        auditParams.put("roleCode", cmd.roleCode());
        auditParams.put("merchantId", merchantId);
        publishAudit("创建角色", auditParams);
        return roleId;
    }

    /**
     * 按「商户 + 角色编码」查询角色ID（服务间内部调用）
     *
     * @param merchantId 所属商户ID，0 表示平台
     * @param roleCode   角色编码
     */
    public Long findRoleIdByCode(Long merchantId, String roleCode) {
        return roleRepository.findByRoleCode(merchantId, roleCode).map(Role::getId).orElse(null);
    }

    @Transactional
    public void updateRole(UpdateRoleRequest request) {
        Long roleId = request.getRoleId();
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
        assertOperable(role);

        // 用户类型创建后不可改：改了它，已成套的菜单会按新类型过滤成空集，
        // 角色静默失效且不报错，比直接拒绝更难排查
        if (request.getUserType() != null
                && !Objects.equals(role.getUserType(), request.getUserType())) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_USER_TYPE_IMMUTABLE,  role.getRoleCode());
        }

        role.updateInfo(RoleRequestConverter.INSTANCE.toUpdateCmd(request));
        roleRepository.update(role);

        publishAudit("更新角色", Map.of("roleId", roleId, "roleCode", role.getRoleCode()));
    }

    @Transactional
    public void deleteRole(Long roleId) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
        assertOperable(role);

        if (role.isBuiltin()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_ROLE_BUILTIN_NOT_DELETABLE,  role.getRoleCode());
        }
        if (roleRepository.isUsedByUsers(roleId)) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_ROLE_IN_USE);
        }

        // 先摘关联行：角色逻辑删除后 role_menu 不会自己消失，
        // 留着就是指向已删角色的悬空记录
        roleMenuRepository.deleteByRoleId(roleId);
        roleRepository.removeById(roleId);
        publishAudit("删除角色", Map.of("roleId", roleId, "roleCode", role.getRoleCode()));
    }

    /**
     * 当前商户可见的角色（平台员工只看平台角色，商户员工只看本店角色）
     */
    public List<RoleVO> getAllRoles() {
        return roleRepository.listAll(currentMerchantIdOrThrow()).stream()
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    /**
     * 当前调用者可分配的角色
     * <p>
     * 目标员工一定与调用者同商户（员工仓储按 {@code merchant_id} 收口），
     * 所以候选集就是本商户的角色，再剔除不能通过授权接口分配的内置主账号角色。
     */
    public List<RoleVO> getAssignableRoles() {
        Long merchantId = currentMerchantIdOrThrow();
        return roleRepository.listAll(merchantId).stream()
                .filter(role -> canAssign(role, merchantId))
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    /**
     * 校验角色是否可分配给目标用户（防越权）
     * <p>
     * 判据按「资源归属」而不是「调用者身份」：
     * <ul>
     *   <li>角色必须是启用中的员工角色</li>
     *   <li><b>角色归属必须等于目标用户归属</b> —— 平台角色不能给商户员工，反之亦然</li>
     *   <li>商户主账号角色只能由开通流程分配</li>
     *   <li>登录用户只能分配权限集是自己权限集子集的角色，防止平台运营把自己提升为平台超管</li>
     * </ul>
     *
     * @param role             目标角色
     * @param targetMerchantId 目标用户的商户归属，{@code 0} 表示平台
     */
    public void assertAssignable(Role role, Long targetMerchantId) {
        role.validateActive();
        if (!Objects.equals(UserType.STAFF.getValue(), role.getUserType())) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_ASSIGN_STAFF_ONLY,  role.getRoleCode());
        }
        if (!role.belongsTo(targetMerchantId)) {
            throw PermissionException.of(AuthI18nKey.AUTH_ROLE_ASSIGN_OTHER_MERCHANT,  role.getRoleCode());
        }
        // 无条件拦截：开通流程不发这条路径（它直接落 yy_user_role）。
        // 不依赖登录上下文判断——员工账号创建走 MQ 线程，那里没有登录信息，
        // 带 isLogin() 条件等于给异步链路开了个后门。
        if (MERCHANT_OWNER_ROLE_CODE.equals(role.getRoleCode())) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_OWNER_ONBOARDING_ONLY);
        }
        Set<String> callerPermissions = currentPermissionCodesOrNull();
        if (callerPermissions != null) {
            Set<String> missing = new HashSet<>(permissionCodesOfRole(role));
            missing.removeAll(callerPermissions);
            if (!missing.isEmpty()) {
                throw PermissionException.of(AuthI18nKey.AUTH_ROLE_ASSIGN_BEYOND_SELF,  role.getRoleCode(),  missing);
            }
        }
    }

    /**
     * 当前调用者是否可以分配该角色（列表过滤用，不抛异常）
     */
    private boolean canAssign(Role role, Long targetMerchantId) {
        try {
            assertAssignable(role, targetMerchantId);
            return true;
        } catch (YouyuException e) {
            // assertAssignable 抛的是统一异常体系（ClientFaultException / BusinessFaultException），
            // 不再是 IllegalArgumentException；接不住会让「可分配角色」列表接口整体报错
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

    public List<RoleVO> getRolesByUserType(Integer userType) {
        return roleRepository.findByUserType(userType, currentMerchantIdOrThrow()).stream()
                .map(RoleConverter.INSTANCE::toVO)
                .collect(Collectors.toList());
    }

    public Page<RoleVO> getRolesPage(Page<?> page, Integer userType) {
        Page<Role> rolePage = roleRepository.findPage(page, userType, currentMerchantIdOrThrow());
        // 原地替换元素：不新建 Page、不新建 list
        return rolePage.transform(RoleConverter.INSTANCE::toVO);
    }

    // ==================== 角色-菜单分配 ====================

    @Transactional
    public void assignMenusToRole(Long roleId, List<Long> menuIds, Integer expectedVersion) {
        Role role = roleRepository.findById(roleId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND, AuthI18nKey.AUTH_ROLE_NOT_FOUND, roleId));
        assertOperable(role);

        if (role.isBuiltin()) {
            throw BusinessFaultException.withKey(GenericErrorCode.STATE_NOT_ALLOWED, AuthI18nKey.AUTH_ROLE_MENU_BUILTIN_LOCKED,  role.getRoleCode());
        }

        List<Long> targetMenuIds = menuIds == null ? Collections.emptyList()
                : menuIds.stream().filter(Objects::nonNull).distinct().collect(Collectors.toList());

        // 菜单必须真实存在，避免 role_menu 里出现悬空 ID
        List<Menu> allMenus = menuRepository.listAll();
        Set<Long> existingMenuIds = allMenus.stream()
                .map(Menu::getId)
                .collect(Collectors.toSet());
        List<Long> unknownMenuIds = targetMenuIds.stream()
                .filter(id -> !existingMenuIds.contains(id))
                .collect(Collectors.toList());
        if (!unknownMenuIds.isEmpty()) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_MENU_NOT_FOUND,  unknownMenuIds);
        }

        // 作用域硬校验：平台角色不能挂商户菜单，商户角色不能挂平台专属菜单。
        // 这层不依赖「权限子集」——子集只是兜底，越界授权本身就该被拒。
        List<Integer> allowedScopes = role.assignableMenuScopes();
        List<String> outOfScope = allMenus.stream()
                .filter(menu -> targetMenuIds.contains(menu.getId()))
                .filter(menu -> menu.getScope() != null && !allowedScopes.contains(menu.getScope()))
                .map(menu -> menu.getName() + "(" + scopeLabel(menu.getScope()) + ")")
                .collect(Collectors.toList());
        if (!outOfScope.isEmpty()) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_MENU_OUT_OF_SCOPE,  outOfScope);
        }

        // 用户类型必须对齐：C 端角色挂 B 端菜单，查询侧按 userType 过滤后一屏都不会显示，
        // 但 role_menu 里会留下永远不生效的关联行，让人误以为「已经授过权」
        List<String> typeMismatch = allMenus.stream()
                .filter(menu -> targetMenuIds.contains(menu.getId()))
                .filter(menu -> menu.getTargetUserType() != null && role.getUserType() != null
                        && !menu.getTargetUserType().equals(role.getUserType()))
                .map(Menu::getName)
                .collect(Collectors.toList());
        if (!typeMismatch.isEmpty()) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_MENU_TYPE_MISMATCH,  typeMismatch);
        }

        // 商户功能上限：平台可能已经给这家店减了功能，商户不能从角色里把它勾回来。
        // 目录父节点按「可用」处理（见 capWithAncestors）：平台取消目录勾选时子菜单仍可能在上限内，
        // 角色侧却还持有目录，严格比对会把「保存角色」变成永远失败的死结；
        // 目录本身没有权限码，只影响菜单树呈现，放行不构成越权。
        if (!role.isPlatformRole()) {
            Set<Long> cap = new HashSet<>(merchantMenuRepository.findMenuIdsByMerchantId(role.getMerchantId()));
            Set<Long> allowed = capWithAncestors(cap, allMenus);
            List<String> beyondCap = allMenus.stream()
                    .filter(menu -> targetMenuIds.contains(menu.getId()))
                    .filter(menu -> !allowed.contains(menu.getId()))
                    .map(Menu::getName)
                    .collect(Collectors.toList());
            if (!beyondCap.isEmpty()) {
                throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_MENU_BEYOND_CAP,  beyondCap);
            }
        }

        // 不允许授予自己未拥有的权限：否则平台运营可以给自己的角色勾上 role:delete / menu:* 完成提权
        Set<String> callerPermissions = currentPermissionCodesOrNull();
        if (callerPermissions != null) {
            Set<String> granting = permissionCodesOfMenus(new HashSet<>(targetMenuIds), role.getUserType());
            granting.removeAll(callerPermissions);
            if (!granting.isEmpty()) {
                throw PermissionException.of(AuthI18nKey.AUTH_ROLE_MENU_NOT_OWNED,  granting);
            }
        }

        // 版本栅栏：菜单是整份替换，先占住这一行再删旧关联。
        // 放在所有校验之后——校验失败不该白白吃掉别人的版本号，也不该白占行锁。
        // 版本优先用前端带回来的：服务端「刚读到的版本」永远是对的，挡不住两个人各读一次再各写一次
        role.setVersion(expectedVersion != null ? expectedVersion : role.getVersion());
        roleRepository.update(role);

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
     * 商户只能操作本商户的角色（按 ID 直接改/删别家角色的入口全在这里收口）
     */
    private void assertOperable(Role role) {
        if (!role.belongsTo(currentMerchantIdOrThrow())) {
            throw PermissionException.of(AuthI18nKey.AUTH_ROLE_FORBIDDEN_OTHER_MERCHANT,  role.getRoleCode());
        }
    }

    // ==================== 商户开通：内置角色模板 ====================

    /**
     * 为新开通的商户初始化角色，并把主账号绑到 {@code MERCHANT_OWNER}
     * <p>
     * 三个模板的关系：
     * <ul>
     *   <li>{@code MERCHANT_OWNER}：内置，锁死不可删、不可改菜单（商户把自己锁死就进不去了）</li>
     *   <li>{@code MERCHANT_ADMIN}：普通角色，开通即拥有全部商户菜单，商户可自由增删改</li>
     *   <li>{@code MERCHANT_STAFF}：普通角色，预置「看商品 / 看订单 / 发货」7 条，商户可按岗位增删</li>
     * </ul>
     * 菜单只取「平台与商户」档，平台专属菜单不会进来。
     * <p>
     * 这是一个内部接口的入口（无登录上下文），所以不做 {@code @Permission}，
     * 归属由入参 {@code merchantId} 显式指定。
     *
     * @param merchantId      新商户ID
     * @param ownerIdentityId 主账号身份ID
     * @return 主账号角色ID
     */
    @Transactional
    public Long initializeMerchantRoles(Long merchantId, Long ownerIdentityId) {
        AssertParam.assertTrue(merchantId != null && merchantId != MerchantScoped.PLATFORM_MERCHANT_ID, AuthI18nKey.AUTH_ROLE_MERCHANT_ID_INVALID,  merchantId);
        UserIdentity owner = userIdentityRepository.findById(ownerIdentityId)
                .orElseThrow(() -> BusinessFaultException.withKey(GenericErrorCode.RESOURCE_NOT_FOUND,
                        AuthI18nKey.AUTH_ROLE_OWNER_IDENTITY_NOT_FOUND, ownerIdentityId));
        // 身份与商户必须对得上：这是内部接口，没有登录上下文可依，传错就是跨租户把主账号角色授出去
        AssertParam.assertTrue(owner.isStaff() && Objects.equals(owner.getMerchantId(), merchantId), AuthI18nKey.AUTH_ROLE_OWNER_MERCHANT_MISMATCH,  ownerIdentityId,  merchantId,  owner.getMerchantId());

        List<Menu> allMenus = menuRepository.listAll();
        List<Long> ownerMenuIds = merchantMenuIds(allMenus);

        // 功能上限：默认等于全部商户菜单，之后由平台在「功能权限」里增减。
        // 角色菜单必须是上限的子集，所以先写上限再建角色。
        merchantMenuRepository.deleteByMerchantId(merchantId);
        merchantMenuRepository.batchInsert(merchantId, ownerMenuIds);

        Long ownerRoleId = createRoleWithMenus(merchantId, MERCHANT_OWNER_ROLE_CODE, "商户主账号",
                "开通商户时自动创建，拥有本店全部权限，不可删除", 1, 1, ownerMenuIds);
        createRoleWithMenus(merchantId, MERCHANT_ADMIN_ROLE_CODE, "商户管理员",
                "开通商户时自动创建，默认拥有本店全部权限，可按需调整", 2, 0, ownerMenuIds);
        // 员工角色预置「一线能用起来的最小集合」：看商品、看订单、发货。
        // 门店实际业务里订单得有人发货，全空会让商户开通后分给员工就是白屏。
        createRoleWithMenus(merchantId, MERCHANT_STAFF_ROLE_CODE, "商户员工",
                "开通商户时自动创建，预置商品/订单查看与发货，可按岗位调整", 3, 0,
                staffMenuIds(allMenus));

        // 幂等：同一身份重复绑定同一条角色会撞 uk_user_role，重试场景直接跳过
        if (!userRoleRepository.existsByUserIdentityIdAndRoleId(ownerIdentityId, ownerRoleId)) {
            userRoleRepository.save(UserRole.create(ownerIdentityId, owner.getUserId(),
                    owner.getUserType(), ownerRoleId));
        }
        cleanPermissionCache(owner.getUserId(), owner.getUserType());

        log.info("商户 {} 角色初始化完成，ownerRoleId: {}, 主账号 identityId: {}",
                merchantId, ownerRoleId, ownerIdentityId);
        return ownerRoleId;
    }

    /**
     * 删除某商户的全部角色（开通失败补偿 / 商户删除时清理）
     * <p>
     * 连同功能上限一起删：上限只对这一家店有意义，商户没了它俩都是孤儿数据。
     * 只删角色本体，不解绑用户：调用方此时已经把主账号身份删掉了。
     */
    @Transactional
    public void deleteMerchantRoles(Long merchantId) {
        if (merchantId == null) {
            return;
        }
        // 0 是平台：listAll(0) 返回的是平台角色，删下去等于把平台后台拆了。
        // 内部接口没有登录上下文，这道校验是唯一兜底。
        if (merchantId <= MerchantScoped.PLATFORM_MERCHANT_ID) {
            throw ClientFaultException.of(AuthI18nKey.AUTH_ROLE_PLATFORM_NO_CLEANUP,  merchantId);
        }
        List<Role> roles = roleRepository.listAll(merchantId);
        for (Role role : roles) {
            roleMenuRepository.deleteByRoleId(role.getId());
            roleRepository.removeById(role.getId());
        }
        merchantMenuRepository.deleteByMerchantId(merchantId);
        log.info("商户 {} 角色与功能上限已清理，角色 {} 个", merchantId, roles.size());
    }

    /**
     * 商户可用的全部菜单ID：面向员工、启用中、且处于「平台与商户」档
     */
    private List<Long> merchantMenuIds(List<Menu> allMenus) {
        return allMenus.stream()
                .filter(menu -> Integer.valueOf(UserType.STAFF.getValue()).equals(menu.getTargetUserType()))
                .filter(menu -> menu.getStatus() == null || menu.getStatus() == 1)
                .filter(menu -> menu.getScope() != null
                        && RoleScope.merchantAssignable().contains(menu.getScope()))
                .map(Menu::getId)
                .collect(Collectors.toList());
    }

    /**
     * 商户员工的默认菜单：商品与订单的查看 + 发货
     * <p>
     * 用 path / 权限码白名单而不是硬编码菜单 ID：ID 会随种子数据调整而漂移，
     * 按路径匹配则在新增商户、重置库之后依然成立。
     * <p>
     * 刻意<b>不给</b>：组织架构（人事权）、角色管理（授权权）、操作日志（审计数据）、
     * 商品/分类的增删改（改价与删除属于管理员职责）。
     */
    private List<Long> staffMenuIds(List<Menu> allMenus) {
        return allMenus.stream()
                .filter(menu -> Integer.valueOf(UserType.STAFF.getValue()).equals(menu.getTargetUserType()))
                .filter(menu -> menu.getStatus() == null || menu.getStatus() == 1)
                .filter(menu -> menu.getScope() != null
                        && RoleScope.merchantAssignable().contains(menu.getScope()))
                .filter(menu -> STAFF_DEFAULT_PATHS.contains(menu.getPath())
                        || STAFF_DEFAULT_CODES.contains(menu.getPermissionCode()))
                .map(Menu::getId)
                .collect(Collectors.toList());
    }

    /**
     * 菜单作用域的中文名，仅用于错误提示
     */
    private String scopeLabel(Integer scope) {
        RoleScope matched = RoleScope.of(scope);
        return matched == null ? "未知作用域" : matched.getDescription();
    }

    /**
     * 菜单ID集合 + 它们的全部祖先目录
     * <p>
     * 用途只有一处：判断角色菜单是否落在商户功能上限内。
     * 平台的「功能权限」弹窗是 {@code check-strictly} 的，取消一个目录不会连带取消子菜单，
     * 于是上限里可能只剩子节点；而角色侧仍持有目录。把祖先视作可用，
     * 既不影响鉴权（目录没有权限码），也不会让商户保存角色时无解。
     */
    private Set<Long> capWithAncestors(Set<Long> menuIds, List<Menu> allMenus) {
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

    private Long createRoleWithMenus(Long merchantId, String roleCode, String roleName,
                                     String description, int sortOrder, int builtin, List<Long> menuIds) {
        if (roleRepository.existsByRoleCode(merchantId, roleCode)) {
            // 开通流程可重试：已建过就复用，不重复插
            return roleRepository.findByRoleCode(merchantId, roleCode)
                    .orElseThrow(() -> new IllegalStateException("角色编码冲突: " + roleCode))
                    .getId();
        }
        Role role = Role.create(new CreateRoleCmd(roleCode, roleName, description,
                UserType.STAFF.getValue(), sortOrder), merchantId, builtin);
        Long roleId = roleRepository.save(role);
        if (!menuIds.isEmpty()) {
            roleMenuRepository.batchInsert(roleId, menuIds);
        }
        return roleId;
    }

    // ==================== 基础设施 ====================

    /**
     * 当前请求的商户归属，{@code 0} 表示平台
     * <p>
     * 角色操作必须是员工发起：顾客（{@code merchantId == null}）没有后台，
     * 系统线程走内部接口时应显式传 merchantId，不能靠这里猜。
     */
    private Long currentMerchantIdOrThrow() {
        Long merchantId = UserContextHolder.getMerchantId();
        AssertBusiness.assertNotNull(merchantId, AuthI18nKey.AUTH_ROLE_NO_MERCHANT_CONTEXT);
        return merchantId;
    }

    private void cleanPermissionCache(Long userId, Integer userType) {
        cacheSyncPublisher.publishCacheClean("auth", "permission", userId + ":" + userType);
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
