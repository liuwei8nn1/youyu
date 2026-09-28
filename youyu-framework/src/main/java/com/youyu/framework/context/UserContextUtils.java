package com.youyu.framework.context;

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
 * 网关需要在转发请求时添加以下请求头：
 * <ul>
 *   <li>X-User-Id: 用户ID</li>
 *   <li>X-User-Sid: 用户身份ID（yy_user_identity.id）</li>
 *   <li>X-User-Name: 用户名</li>
 *   <li>X-User-Type: 用户类型（customer/staff）</li>
 *   <li>X-User-Roles: 角色列表（逗号分隔）</li>
 *   <li>X-Merchant-Id: 所属商户ID（平台员工为空）</li>
 *   <li>X-Is-Owner: 是否商户主账号（true/false）</li>
 *   <li>X-Device-Id: 设备ID</li>
 *   <li>Yy-RootTrace-Id: 链路追踪ID</li>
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
    public static final String USER_ID_HEADER = "X-User-Id";
    /** 用户身份ID请求头（yy_user_identity.id，auth 领域主键） */
    public static final String SID_HEADER = "X-User-Sid";
    /** 用户名请求头 */
    public static final String USER_NAME_HEADER = "X-User-Name";
    /** 用户类型请求头 */
    public static final String USER_TYPE_HEADER = "X-User-Type";
    /** 用户角色请求头 */
    public static final String USER_ROLES_HEADER = "X-User-Roles";
    /** 设备ID请求头 */
    public static final String DEVICE_ID_HEADER = "X-Device-Id";
    /** 所属商户ID请求头（平台员工不传） */
    public static final String MERCHANT_ID_HEADER = "X-Merchant-Id";
    /** 是否商户主账号请求头 */
    public static final String IS_OWNER_HEADER = "X-Is-Owner";

    /**
     * 不可信请求头（客户端伪造则等同于越权，网关必须先剥离再按 Token 重新注入）
     */
    public static final String[] TRUSTED_HEADERS = {
            USER_ID_HEADER, SID_HEADER, USER_NAME_HEADER, USER_TYPE_HEADER, USER_ROLES_HEADER,
            DEVICE_ID_HEADER, MERCHANT_ID_HEADER, IS_OWNER_HEADER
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
        return userInfo;
    }

    /**
     * 从 HTTP 请求中提取用户信息（不设置到 ThreadLocal）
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

        Long userId = NumberUtil.getLong(userIdStr);
        Long sid = NumberUtil.getLong(request.getHeader(SID_HEADER));
        String username = request.getHeader(USER_NAME_HEADER);
        Integer userType = NumberUtil.getInt(request.getHeader(USER_TYPE_HEADER));
        String roles = request.getHeader(USER_ROLES_HEADER);
        Long deviceId = NumberUtil.getLong(request.getHeader(DEVICE_ID_HEADER));
        Long merchantId = NumberUtil.getLong(request.getHeader(MERCHANT_ID_HEADER));
        Boolean isOwner = Boolean.parseBoolean(request.getHeader(IS_OWNER_HEADER));

        return UserInfo.builder()
                .sid(sid)
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(roles)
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