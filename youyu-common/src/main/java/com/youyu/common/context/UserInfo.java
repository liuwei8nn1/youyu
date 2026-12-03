package com.youyu.common.context;

import java.io.Serial;
import java.io.Serializable;
import java.util.*;

import com.youyu.common.util.StringUtil;
import lombok.*;

/**
 * 用户上下文信息
 * <p>
 * 从网关传递的请求头中提取的用户信息。
 * <p>
 * <b>本类刻意做成不可变</b>（只留 getter，没有 setter），原因有二：
 * <ol>
 *   <li>{@link #EMPTY} 是<b>全局共享的单例</b>，任何一处 {@code UserInfo.EMPTY.setMerchantId(x)}
 *       都会让之后所有「未登录」请求都带上这个商户 —— 于是
 *       {@code MerchantScopedRepositoryImpl} 的 {@code merchant_id} 边界被整体绕过，
 *       且污染范围是整个进程、跨请求、跨用户</li>
 *   <li>它承载的是<b>鉴权与数据边界</b>（{@link #isPlatformStaff()} /
 *       {@link #isMerchantStaff()} 直接决定能看到哪些数据），可变的身份对象
 *       天然不该存在于这个位置</li>
 * </ol>
 * 需要构造请用 {@link #builder()}。
 * <p>
 * 放在 {@code youyu-common} 而不是 {@code youyu-framework}：它是纯数据契约，
 * 不依赖 Web / 数据库 / MQ，却要被 {@code *-api}（Feign 契约、权限注解）和
 * 网关共用 —— 放在 framework 会让每个引用 api 的服务都传递依赖整个技术栈。
 * <p>
 * {@code merchantId} 语义：{@code 0} = 平台员工（不受商户边界约束），
 * 正整数 = 该商户员工，{@code null} = 无商户归属（C 端顾客、系统线程）。
 */
@Getter
@Builder
@AllArgsConstructor
@ToString
@EqualsAndHashCode
public class UserInfo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 未登录用户的单例。全局共享且不可变，放心引用 */
    public static final UserInfo EMPTY = UserInfo.builder().build();

    private static final List<String> EMPTY_ROLES = Collections.emptyList();

    public static final String JWT_USERINFO = "userInfo";
    public static final String JWT_SID = "sid";  // 用户身份ID (yy_user_identity.id)
    public static final String JWT_USERID = "userId";
    public static final String JWT_USERTYPE = "userType";
    public static final String JWT_USERNAME = "userName";
    public static final String JWT_ROLES = "roles";
    public static final String JWT_ROLE_IDS = "roleIds";
    public static final String JWT_DEVICEID = "deviceId";
    public static final String JWT_MERCHANTID = "merchantId";
    public static final String JWT_ISOWNER = "isOwner";
    /** Token 类型：access / refresh，用于区分访问令牌与刷新令牌 */
    public static final String JWT_TOKEN_TYPE = "tokenType";
    /** 记住登录标记（仅 refresh token）：true=持久登录，false=会话级登录 */
    public static final String JWT_REMEMBER = "remember";
    /**
     * 是否强制修改密码（首次登录 / 管理员重置后为 true）
     * <p>
     * 该标记写进 Token 后由网关拦截：为 true 时只放行「改密码 / 登出 / 刷新」三个入口，
     * 其余接口一律 403，避免初始密码在改密前被用来做别的操作。
     * <p>
     * <b>仅员工（{@link UserType#STAFF}）硬拦截</b>：顾客密码由本人设置，
     * 硬拦会阻断 C 端浏览/下单；顾客侧如需约束由具体业务接口做软提示。
     */
    public static final String JWT_MUST_CHANGE_PASSWORD = "mustChangePwd";
    /**
     * 上次校验设备记录的时间（epoch 秒）
     * <p>
     * 仅用于刷新 Token 时按间隔回查 {@code yy_user_device}，避免每次 refresh 都打 DB；
     * 登录时写入，校验通过后随滚动刷新继续携带。
     */
    public static final String JWT_LAST_VERIFIED_AT = "lastVerifiedAt";
    /** 平台商户ID（平台自身是 0 号特殊商户） */
    public static final long PLATFORM_MERCHANT_ID = 0L;

    /**
     * 用户身份ID (session identity, yy_user_identity.id)
     * <p>
     * Auth 领域的主键，用于授权相关查询
     */
    private final Long sid;

    /** 用户ID */
    private final Long userId;

    /** 用户名 */
    private final String username;

    /**
     * 用户类型
     * @see UserType
     */
    private final Integer userType;

    /**
     * 所属商户ID
     * <p>{@code 0} 表示平台员工（不受商户数据边界约束，可见全平台数据）
     * <p>正整数表示该商户的员工，B 端数据查询必须限定在此商户内
     * <p>{@code null} 表示没有商户归属（C 端顾客、无登录上下文的系统线程）
     */
    private final Long merchantId;

    /**
     * 是否商户主账号
     * <p>主账号拥有所属商户的全部数据权限，且不可被删除（避免商户把自己锁死）
     */
    private final Boolean isOwner;

    /** 角色列表（逗号分隔） */
    private final String roles;

    /**
     * 角色ID列表（逗号分隔）
     * <p>
     * 与 {@link #roles} 并存：{@code roles} 是编码，用于「是不是某个内置角色」这类判断；
     * {@code roleIds} 是主键，用于需要<b>精确指向某一条角色</b>的场景。
     * <p>
     * 典型场景是消息受众：{@code role_code} 只在商户内唯一（两家店都可以有
     * {@code STORE_MANAGER}），按编码匹配会把别家店的同名角色一起命中，
     * 所以按角色 ID 比对才是安全的。
     */
    private final String roleIds;

    /**
     * {@link #roleIds} 拆分成列表后的结果，按需计算一次
     */
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private transient List<Long> roleIdList;

    /**
     * {@link #roles} 拆分成列表后的结果，按需计算一次
     * <p>
     * 唯一的可变成员，但它只是 {@link #roles} 的派生缓存，
     * 所以必须排除在 {@code equals}/{@code hashCode}/{@code toString} 之外，
     * 否则「先调过 getRoleList() 再比较」会得到不同结果。
     */
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private transient List<String> roleList;

    /** 设备id */
    private final Long deviceId;

    /**
     * 是否必须先修改密码（首次登录 / 管理员重置后）
     * <p>
     * 来自 Token claim，不参与数据边界判断；为 {@code true} 时网关只放行改密相关入口。
     */
    private final Boolean mustChangePassword;

    /**
     * 上次校验设备记录的时间（epoch 秒）
     * <p>
     * 值为 {@code null} 表示旧 Token 尚未携带该 claim，refresh 时需要先校验一次。
     */
    private final Long lastVerifiedAt;

    /** 判断是否为空（userId 为 null 表示未登录）*/
    public boolean isEmpty() {
        return userId == null;
    }

    /** 判断是否已登录 */
    public boolean isLogin() {
        return userId != null;
    }

    /** 获取角色列表,空列表表示无角色(放回的空列表是不可变的，不会被修改) */
    @NonNull
    public List<String> getRoleList() {
        if (roleList == null) {
            if (StringUtil.isEmpty(roles)) {
                roleList = EMPTY_ROLES;
            } else {
	            roleList = StringUtil.splitAsStringList(roles);
            }
        }
        return roleList;
    }

    /**
     * 获取角色ID列表，空列表表示无角色（返回的空列表不可变）
     * <p>
     * Token 里没有该字段时（历史 Token / 内部调用）返回空列表，调用方需自行决定是否降级，
     * 不要把它当成「拥有全部角色」。
     */
    @NonNull
    public List<Long> getRoleIdList() {
        if (roleIdList == null) {
            roleIdList = StringUtil.isEmpty(roleIds)
                    ? Collections.emptyList()
                    : StringUtil.splitAsStringList(roleIds).stream()
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Long::valueOf)
                            .toList();
        }
        return roleIdList;
    }

    public boolean isPlatformStaff() {
        return isStaff() && isPlatformMerchant();
    }

    public boolean isMerchantStaff() {
        return isStaff() && merchantId != null && merchantId != PLATFORM_MERCHANT_ID;
    }

    /** 是否属于平台（0 号商户） */
    public boolean isPlatformMerchant() {
        return merchantId != null && merchantId == PLATFORM_MERCHANT_ID;
    }

    private boolean isStaff() {
        return UserType.STAFF.getValue().equals(userType);
    }

    /** 判断是否商户主账号 */
    public boolean isOwnerAccount() {
        return Boolean.TRUE.equals(isOwner);
    }

    /** 是否处于「必须先修改密码」状态（首次登录 / 管理员重置后） */
    public boolean mustChangePassword() {
        return Boolean.TRUE.equals(mustChangePassword);
    }

    public boolean isCustomer() {
        return UserType.CUSTOMER.getValue().equals(userType);
    }

    public UserType getUserTypeEnum() {
        return UserType.of(userType);
    }


}
