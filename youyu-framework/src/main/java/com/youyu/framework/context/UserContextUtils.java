package com.youyu.framework.context;

import com.youyu.common.context.UserInfo;
import com.youyu.common.util.NumberUtil;
import com.youyu.common.util.StringUtil;
import com.youyu.framework.context.web.util.TraceIdGenerator;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

/**
 * 用户上下文工具类
 * <p>
 * 提供从 HTTP 请求中提取用户信息并自动设置到 UserContextHolder 的功能
 * <p>
 * 网关需要在转发请求时添加以下请求头。
 * <b>注意：除 YY-User-Id 外，其余都是「值非 null 才写」，所以「header 缺失」= 「该字段为 null」</b>
 * （最典型的是 YY-Merchant-Id，顾客没有，平台员工为 0）：
 * <ul>
 *   <li>YY-User-Id: 用户ID</li>
 *   <li>YY-User-Sid: 用户身份ID（yy_user_identity.id）</li>
 *   <li>YY-User-Name: 用户名</li>
 *   <li>YY-User-Type: 用户类型（customer/staff）</li>
 *   <li>YY-User-Roles: 角色列表（逗号分隔）</li>
 *   <li>YY-Merchant-Id: 所属商户ID。<b>平台员工为 0，顾客没有这个 header</b>，
 *       平台员工解析为 0（平台自营这一个商户），顾客为 null</li>
 *   <li>YY-Is-Owner: 是否商户主账号（true/false）</li>
 *   <li>YY-Device-Id: 设备ID</li>
 *   <li>YY-RootTrace-Id: 链路追踪ID</li>
 * </ul>
 * <p>
 * 使用示例：
 * <pre>{@code
 * // 在 Filter 中
 * public void doFilter(ServletRequest req, ServletResponse resp, FilterChain chain) {
 *     HttpServletRequest request = (HttpServletRequest) req;
 *     try {
 *         // 提取并设置用户信息到 ThreadLocal
 *         UserInfo userInfo = UserContextUtils.extractAndSet(request);
 *         
 *         // 业务逻辑...
 *         
 *     } finally {
 *         // 清理上下文
 *         UserContextHolder.clear();
 *     }
 * }
 * }</pre>
 *
 * @author LiuWei
 * @since 2026/4/23
 */
public class UserContextUtils {

    /** 用户ID请求头 */
    public static final String USER_ID_HEADER = "YY-User-Id";
    /** 用户身份ID请求头（yy_user_identity.id，auth 领域主键） */
    public static final String SID_HEADER = "YY-User-Sid";
    /** 用户名请求头 */
    public static final String USER_NAME_HEADER = "YY-User-Name";
    /** 用户类型请求头 */
    public static final String USER_TYPE_HEADER = "YY-User-Type";
    /** 用户角色请求头 */
    public static final String USER_ROLES_HEADER = "YY-User-Roles";
    /** 用户角色ID请求头（逗号分隔，与 YY-User-Roles 的编码一一对应） */
    public static final String USER_ROLE_IDS_HEADER = "YY-User-Role-Ids";
    /** 设备ID请求头 */
    public static final String DEVICE_ID_HEADER = "YY-Device-Id";
    /** 所属商户ID请求头（0=平台自营，顾客不传） */
    public static final String MERCHANT_ID_HEADER = "YY-Merchant-Id";
    /** 是否商户主账号请求头 */
    public static final String IS_OWNER_HEADER = "YY-Is-Owner";

    /**
     * 不可信请求头（客户端伪造则等同于越权，网关必须先剥离再按 Token 重新注入）
     */
    public static final String[] TRUSTED_HEADERS = {
            USER_ID_HEADER, SID_HEADER, USER_NAME_HEADER, USER_TYPE_HEADER, USER_ROLES_HEADER,
            USER_ROLE_IDS_HEADER, DEVICE_ID_HEADER, MERCHANT_ID_HEADER, IS_OWNER_HEADER
    };

    /**
     * 从 HTTP 请求中提取用户信息并设置到 UserContextHolder
     * <p>
     * 这是最常用的方法，一次性完成提取和设置
     *
     * @param request HTTP 请求
     * @return 提取的用户信息对象
     */
    @NonNull
    public static UserInfo extractAndSet(@Nullable HttpServletRequest request) {
        UserInfo userInfo = extract(request);
        UserContextHolder.setUserInfo(userInfo);
        // 商户号同步一份到 MerchantContextHolder：仓储统一从那里读，
        // 异步入口（runAsMerchant）与同步请求读同一个地方，不用去伪造 UserInfo
        MerchantContextHolder.setMerchantId(userInfo.getMerchantId());
        return userInfo;
    }

    /**
     * 从 HTTP 请求中提取用户信息（不设置到 ThreadLocal）
     * <p>
     * <b>「缺失的请求头」与「值为 null」在这套体系里是同一件事</b>：网关
     * {@code JwtFilter} 只在值非 null 时才写入对应 header，所以「没有这个 header」
     * 就等于「这个字段是 null」。因此下面每个可选字段都必须用
     * {@link NumberUtil} 的<b>可空重载</b>解析：
     * <ul>
     *   <li>{@code merchantId}：顾客天然为 null（不属于任何商户）；平台员工为 0，
     *       网关不会写 {@code YY-Merchant-Id} → <b>这是最常缺失的一个</b></li>
     *   <li>{@code deviceId} / {@code sid} / {@code userType}：老 Token 或非登录态
     *       来源的调用都可能缺失</li>
     * </ul>
     * <p>
     * <b>绝不能用 {@code NumberUtil.getLong(Object)} / {@code getInt(Object)} 单参重载</b>
     * —— 那两个重载没有 null 保护，内部是 {@code value instanceof Number ? ... : value.toString()}，
     * 传 null 会直接 {@code NullPointerException}。本方法是 {@code GlobalLogFilter} 在
     * 每个请求的最前面调用的，一旦 NPE 就是整条链路 500，且只对「经网关 + 顾客/平台员工
     * token」的请求触发（Feign 内部调用不带 {@code YY-User-Id}，在下面 early return 了），
     * 很容易漏测。
     *
     * @param request HTTP 请求
     * @return 用户信息对象，如果请求为空或缺少用户ID则返回空的 UserInfo {@link UserInfo#EMPTY}
     */
    @NonNull
    public static UserInfo extract(@Nullable HttpServletRequest request) {
        if (request == null) {
            return UserInfo.EMPTY;
        }

        String userIdStr = request.getHeader(USER_ID_HEADER);
        if (StringUtil.isEmpty(userIdStr)) {
            return UserInfo.EMPTY;
        }

        // userId 上面已保证非空，用单参重载安全；其余字段一律用可空重载
        Long userId = NumberUtil.getLong(userIdStr);
        Long sid = NumberUtil.getLong(request.getHeader(SID_HEADER), (Long) null);
        String username = request.getHeader(USER_NAME_HEADER);
        Integer userType = NumberUtil.getInteger(request.getHeader(USER_TYPE_HEADER), null);
        String roles = request.getHeader(USER_ROLES_HEADER);
        String roleIds = request.getHeader(USER_ROLE_IDS_HEADER);
        Long deviceId = NumberUtil.getLong(request.getHeader(DEVICE_ID_HEADER), (Long) null);
        // null = 顾客（无商户归属）；0 = 平台员工，见 UserInfo#isPlatformStaff
        Long merchantId = NumberUtil.getLong(request.getHeader(MERCHANT_ID_HEADER), (Long) null);
        Boolean isOwner = Boolean.parseBoolean(request.getHeader(IS_OWNER_HEADER));

        return UserInfo.builder()
                .sid(sid)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(roles)
                .roleIds(roleIds)
                .deviceId(deviceId)
                .merchantId(merchantId)
                .isOwner(isOwner)
                .build();
    }

    /**
     * 从 HTTP 请求中提取用户ID
     *
     * @param request HTTP 请求
     * @return 用户ID，如果不存在则返回 null
     */
    @Nullable
    public static Long extractUserId(@Nullable HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String userIdStr = request.getHeader(USER_ID_HEADER);
        return StringUtil.isEmpty(userIdStr) ? null : NumberUtil.getLong(userIdStr);
    }

    /**
     * 从 HTTP 请求头中提取根 TraceId
     * <p>
     * 根 TraceId 存储在 {@link TraceIdGenerator#ROOT_TRACE_ID_HEADER} 请求头中，
     * 网关或上游服务生成并透传。
     *
     * @param request HTTP 请求
     * @return 根 TraceId，不存在则返回 null
     */
    @Nullable
    public static String extractRootTraceId(@Nullable HttpServletRequest request) {
        return TraceIdGenerator.getRootTraceId(request);
    }
}