package com.youyu.auth.sdk;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.youyu.auth.api.client.AuthFeignClient;
import com.youyu.auth.api.model.Permission;
import com.youyu.auth.api.model.PermissionLevel;
import com.youyu.framework.context.UserType;
import com.youyu.framework.cache.sync.core.CacheCleanHandler;
import com.youyu.framework.context.UserInfo;
import com.youyu.framework.context.web.util.RequestContextUtil;
import com.youyu.common.model.Result;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * 认证服务 SDK 客户端
 * <p>
 * 提供权限检查能力，权限码集合走 Caffeine 本地缓存（{@code expireAfterAccess} 30 分钟，
 * 最大 5 万条）。另有一个独立的「回源失败抑制」缓存（3 分钟），
 * 避免 auth-service 挂掉时把每个请求都打成一次超时。
 * <p>
 * 权限码分两类：
 * <ul>
 *   <li><b>内置码</b>（{@code NONE}/{@code LOGIN}/{@code CUSTOMER}/{@code STAFF}/{@code MERCHANT}）：
 *       纯本地判断，不查 auth-service</li>
 *   <li><b>业务权限码</b>（如 {@code order:view}）：回源 auth-service 取该用户的权限码集合</li>
 * </ul>
 * <p>使用示例:</p>
 * <pre>{@code
 * @Autowired
 * private AuthServiceClient authServiceClient;
 *
 * public void checkPermission() {
 *     // 用当前请求上下文里的用户（推荐：UserContextHolder / RequestContextUtil 取到的）
 *     UserInfo me = UserContextHolder.getUserInfo();
 *
 *     // 内置码，零远程调用
 *     boolean isMerchant = authServiceClient.hasPermission(me, Permission.MERCHANT);
 *
 *     // 业务权限码，回源 auth-service
 *     boolean canCreate = authServiceClient.hasPermission(me, "order:create");
 *
 *     // 附加校验用户类型（不写 @Permission(userType=) 时在业务层手动加）
 *     boolean canExport = authServiceClient.hasPermission(me, "order:export", UserType.STAFF);
 * }
 * }</pre>
 * <p>
 * <b>反模式</b>：不要用 {@code hasPermission(Long, Integer, String, UserType)} 这个
 * 「按 id 查」的 4 参重载去做「当前用户能否操作某条数据」鉴权 —— 它构造的 UserInfo
 * 不带 merchantId，{@code MERCHANT} 内置码会恒为 false（fail closed）。
 * 「能操作哪些数据」由 {@code MerchantScopedRepositoryImpl} 的 merchant_id 边界负责。
 */
@Slf4j
public class AuthServiceClient implements CacheCleanHandler {

    private final AuthFeignClient authFeignClient;

    /**
     * 使用 Caffeine 本地缓存：key = "userId:userType", value = 权限码集合
     */
    private final Cache<String, Set<String>> permissionCache = Caffeine.newBuilder()
            .expireAfterAccess(30, TimeUnit.MINUTES)
            .maximumSize(50000)  // 最大缓存50000个用户
            .build();


    private final Cache<String, Byte> remoteGetUserPermissionsErr = Caffeine.newBuilder()
            .expireAfterWrite(3, TimeUnit.MINUTES)  // 写入后3分钟过期
            .maximumSize(1000)
            .build();


    /**
     * 字符串规范器（方案 B - 可选）
     * <p>
     * 用于替代 String.intern()，适用于权限码种类非常多（> 10000）的场景
     * 优势：可监控、可清理、不受 JVM StringTable 限制
     * 劣势：需要额外维护，内存占用略高（约多 7-8 KB）
     * <p>
     * 使用方法：将 getUserPermissions() 中的 .map(String::intern) 改为 .map(this::canonicalize)
     */
    // private static final ConcurrentHashMap<String, String> STRING_CANONICALIZER = new ConcurrentHashMap<>(256);

    public AuthServiceClient(AuthFeignClient authFeignClient) {
        this.authFeignClient = authFeignClient;
    }

    /**
     * 检查当前用户是否有指定权限
     *
     * @param permissionCode 权限码
     * @return true-有权限，false-无权限
     */
    public boolean hasPermission(String permissionCode) {
        UserInfo userInfo = RequestContextUtil.getCurrentUserInfo();
        if (userInfo.isEmpty()) {
            log.warn("用户未登录，无法检查权限");
            return false;
        }
        return hasPermission(userInfo, permissionCode, UserType.UNKNOWN);
    }

    /**
     * 检查指定登录用户是否有指定权限
     * <p>
     * 内置权限码（NONE/LOGIN/CUSTOMER/STAFF/MERCHANT）走 {@link PermissionLevel}
     * 内存判断，其余走角色-菜单权限码查询。
     *
     * @param userInfo       登录用户信息（需含 merchantId 才能判定 MERCHANT 级别）
     * @param permissionCode 权限码
     * @return true-有权限，false-无权限
     */
    public boolean hasPermission(UserInfo userInfo, String permissionCode) {
        return hasPermission(userInfo, permissionCode, UserType.UNKNOWN);
    }

    /**
     * 检查指定登录用户是否有指定权限，并可附加用户类型限制
     *
     * @param userInfo       登录用户信息
     * @param permissionCode 权限码
     * @param checkUserType  额外的用户类型限制，{@link UserType#UNKNOWN} 表示不限制
     * @return true-有权限，false-无权限
     */
    public boolean hasPermission(UserInfo userInfo, String permissionCode, UserType checkUserType) {
        if (userInfo == null || !userInfo.isLogin() || permissionCode == null) {
            log.warn("参数不能为空: userInfo={}, permissionCode={}", userInfo, permissionCode);
            return false;
        }

        // 内置权限码常量是大写（NONE/LOGIN/CUSTOMER/STAFF/MERCHANT），入参统一大写后匹配
        final String code = permissionCode.toUpperCase(Locale.ROOT);
        boolean hasPermission = switch (code) {
            // 内置权限码：通过 PermissionLevel 快速判断（不需要查数据库）
            case Permission.NONE -> true;
            case Permission.LOGIN,
                 Permission.CUSTOMER,
                 Permission.STAFF,
                 Permission.MERCHANT -> PermissionLevel.fromCode(code).isAllowed(userInfo);
            // 自定义权限码：查询数据库的角色-菜单权限。
            // 这里必须用 normalize() 而不是原始 permissionCode —— 集合侧已统一小写，
            // 否则写 @Permission("Role:Create") 会静默判否（fail closed，表现为「有权限却 403」）。
            default -> hasBusinessPermission(userInfo, permissionCode);
        };

        // 附加的用户类型限制
        if (hasPermission && checkUserType != UserType.UNKNOWN) {
            hasPermission = checkUserType == UserType.of(userInfo.getUserType());
        }

        log.debug("权限检查: userId={}, userType={}, merchantId={}, permissionCode={}, result={}",
                userInfo.getUserId(), userInfo.getUserType(), userInfo.getMerchantId(), permissionCode, hasPermission);
        return hasPermission;
    }

    /**
     * 检查指定用户是否有指定权限
     * <p>
     * <b>注意</b>：本方法拿不到 {@code merchantId}，因此 {@link Permission#MERCHANT}
     * 级别恒为 false（fail closed）。需要商户维度的判断请用
     * {@link #hasPermission(UserInfo, String)}。
     *
     * @param userId         用户ID
     * @param userType       用户类型
     * @param permissionCode 权限码
     * @return true-有权限，false-无权限
     */
    public boolean hasPermission(Long userId, Integer userType, String permissionCode, UserType checkUserType) {
        if (userId == null || userType == null || permissionCode == null) {
            log.warn("参数不能为空: userId={}, userType={}, permissionCode={}", userId, userType, permissionCode);
            return false;
        }
        UserInfo userInfo = UserInfo.builder()
                .userId(userId)
                .userType(userType)
                .build();
        return hasPermission(userInfo, permissionCode, checkUserType);
    }

    /**
     * 检查当前用户是否有任一权限
     *
     * @param permissionCodes 权限码列表
     * @return true-有任一权限，false-无任何权限
     */
    public boolean hasAnyPermission(String... permissionCodes) {
        UserInfo userInfo = RequestContextUtil.getCurrentUserInfo();
        if (userInfo.isEmpty()) {
            return false;
        }
        return hasAnyPermission(userInfo.getUserId(), userInfo.getUserType(), permissionCodes);
    }

    /**
     * 检查指定用户是否有任一权限
     *
     * @param userId          用户ID
     * @param userType        用户类型
     * @param permissionCodes 权限码列表
     * @return true-有任一权限，false-无任何权限
     */
    public boolean hasAnyPermission(Long userId, Integer userType, String... permissionCodes) {
        if (permissionCodes == null || permissionCodes.length == 0) {
            return false;
        }

        Set<String> permissions = getUserPermissions(userId, userType);
        for (String code : permissionCodes) {
            if (code != null && permissions.contains(normalize(code))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 检查当前用户是否有所有权限
     *
     * @param permissionCodes 权限码列表
     * @return true-有所有权限，false-缺少任一权限
     */
    public boolean hasAllPermissions(String... permissionCodes) {
        UserInfo userInfo = RequestContextUtil.getCurrentUserInfo();
        if (userInfo.isEmpty()) {
            return false;
        }
        return hasAllPermissions(userInfo.getUserId(), userInfo.getUserType(), permissionCodes);
    }

    /**
     * 检查指定用户是否有所有权限
     *
     * @param userId          用户ID
     * @param userType        用户类型
     * @param permissionCodes 权限码列表
     * @return true-有所有权限，false-缺少任一权限
     */
    public boolean hasAllPermissions(Long userId, Integer userType, String... permissionCodes) {
        if (permissionCodes == null || permissionCodes.length == 0) {
            return true;
        }

        Set<String> permissions = getUserPermissions(userId, userType);
        for (String code : permissionCodes) {
            if (code == null || !permissions.contains(normalize(code))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 业务权限码的规范化：统一小写。
     * <p>
     * <b>为什么要统一</b>：权限码在 DB（{@code yy_sys_menu.permission_code}）里是
     * 小写冒号风格（{@code user:view}、{@code role:create}），而调用方写
     * {@code @Permission("...")} 时可能手写成任意大小写。两侧不归一就会
     * 「集合里有、查询不中」→ 静默判否（fail closed），现场表现是
     * 「明明授权了还是 403」，极难排查。
     * <p>
     * 归一方向选小写，是因为 DB 是唯一数据源、也是约定俗成的写法；
     * 集合侧在 {@link #remoteGetUserPermissions} 装缓存时就地归一，
     * 所以即使有人手工往 DB 里写了大写权限码也能匹配上。
     * <p>
     * 用 {@link Locale#ROOT} 而不是默认 locale：土耳其语环境下
     * {@code "I".toLowerCase()} 会变成无点的 {@code ı}，导致权限码错配。
     * 内置码的 {@code toUpperCase} 同理。
     */
    @NonNull
    private static String normalize(@NonNull String permissionCode) {
        return permissionCode.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 判断业务权限码（非内置码）是否命中用户的角色-菜单权限集合
     */
    private boolean hasBusinessPermission(@NonNull UserInfo userInfo, @NonNull String permissionCode) {
        return getUserPermissions(userInfo.getUserId(), userInfo.getUserType())
                .contains(normalize(permissionCode));
    }

    /**
     * 获取用户的权限码集合（本地 Caffeine 缓存 + 框架分布式失效通道）
     * <p>
     * 注意：这里<b>没有</b> Redis 值缓存。Caffeine 是唯一的值存储，
     * 跨节点失效靠 {@link #cacheSync}（框架的缓存同步通道）广播。
     * <p>
     * <b>fail closed</b>：回源失败（auth-service 不可用）时
     * {@link #remoteGetUserPermissions} 返回 null，此处转成空集合，
     * 即「查不到权限」= 拒绝，而不是放行。
     * <p>
     * <b>返回值已统一小写</b>（{@link #normalize}），与 {@code @Permission} 的大小写写法无关。
     *
     * @param userId   用户ID
     * @param userType 用户类型
     * @return 权限码集合（全小写）
     */
    @NonNull
    public Set<String> getUserPermissions(Long userId, Integer userType) {
        String cacheKey = buildCacheKey(userId, userType);
        Set<String> cachedPermissions =  permissionCache.get(cacheKey,(k) -> {
                // Caffeine 的 loader 只在未命中时执行，这里即缓存 miss（随后写入）
                log.debug("Caffeine 未命中，回源 auth-service: userId：{} userType：{} cacheKey：{}", userId, userType, k);
                return remoteGetUserPermissions(userId, userType, cacheKey);
            }
        );
        return cachedPermissions == null ? Collections.emptySet() : cachedPermissions;
    }

    private @Nullable Set<String> remoteGetUserPermissions(Long userId, Integer userType,String cacheKey) {
        try {
            if(remoteGetUserPermissionsErr.getIfPresent(cacheKey) == null){
                Result<List<String>> result = authFeignClient.getUserPermissions(userId, userType);
                if (result != null && result.isSuccess() && result.getData() != null) {
                    // 集合侧就地归一为小写，与 normalize() 的查询侧对齐（见 normalize 的说明）。
                    // 不归一的话，手写大写权限码会「有权限却 403」。
                    // 对权限码调用 intern()，利用 JVM 字符串常量池减少重复字符串的内存占用
                    // 原理：相同内容的字符串共享同一对象引用，避免堆上创建多个副本
                    // 适用场景：权限码种类有限（< 1000 种）、重复率高
                    // 内存节省：对于 50000 用户 × 20 权限/用户，可节省约 60-70 MB
                    return result.getData().stream()
                            .filter(Objects::nonNull)
                            .map(AuthServiceClient::normalize)
                            .map(String::intern)
                            .collect(Collectors.toCollection(LinkedHashSet::new));
                }
            }
        } catch (Exception e) {
            log.error("获取用户权限失败: userId={}, userType={}", userId, userType, e);
            remoteGetUserPermissionsErr.put(cacheKey, (byte) 1);
        }
        return null;
    }

    /**
     * 清除指定用户的权限缓存（同时清除L1和L2缓存）
     *
     * @param userId   用户ID
     * @param userType 用户类型
     */
    public void evictPermissionCache(Long userId, Integer userType) {
        String cacheKey = buildCacheKey(userId, userType);
        
        // 清除 L1 Caffeine 缓存
        permissionCache.invalidate(cacheKey);
        log.debug("清除Caffeine L1缓存: {}", cacheKey);
    }

    /**
     * 清除所有权限缓存
     */
    public void evictAllPermissionCache() {
        long size = permissionCache.estimatedSize();
        permissionCache.invalidateAll();
        log.info("清除所有权限缓存，共 {} 条", size);
    }

    /**
     * 构建缓存 Key
     *
     * @param userId   用户ID
     * @param userType 用户类型
     * @return 缓存 Key
     */
    private String buildCacheKey(Long userId, Integer userType) {
        return userId + ":" + userType;
    }

    @Override
    public String supportType() {
        return "auth";
    }

    @Override
    public String supportSubType() {
        return "permission";
    }

    @Override
    public void cacheSync(String type, String subType, String cacheKey, Map<String, String> metadata) {
        // cacheKey 为空表示全量清理（如菜单增删改影响所有用户），否则精确清理单个用户
        if (cacheKey == null || cacheKey.isEmpty()) {
            long size = permissionCache.estimatedSize();
            permissionCache.invalidateAll();
            log.info("缓存同步：全量清理权限缓存，共 {} 条", size);
        } else {
            permissionCache.invalidate(cacheKey);
        }
    }

    // ==================== 方案 B：手动字符串规范器（可选） ====================
    
    /**
     * 字符串规范化方法（方案 B）
     * <p>
     * 当权限码种类非常多（> 10000）或需要精确控制时使用此方案替代 intern()
     * <p>
     * 优势：
     * 1. 完全可控：可以监控命中率、动态清理、设置最大容量
     * 2. 不影响 JVM 全局 StringTable
     * 3. 高并发性能更好（ConcurrentHashMap 分段锁）
     * <p>
     * 劣势：
     * 1. 需要额外维护生命周期
     * 2. 内存占用略高于 intern()（约多 7-8 KB，可忽略）
     * <p>
     * 启用方法：
     * 1. 取消注释 STRING_CANONICALIZER 字段
     * 2. 将 getUserPermissions() 中的 .map(String::intern) 改为 .map(this::canonicalize)
     *
     * @param s 待规范的字符串
     * @return 规范化的字符串（相同内容返回同一对象引用）
     */
    // private String canonicalize(String s) {
    //     if (s == null) {
    //         return null;
    //     }
    //     // computeIfAbsent 保证相同内容返回同一对象引用
    //     return STRING_CANONICALIZER.computeIfAbsent(s, k -> k);
    // }
}
