package com.youyu.framework.context;

import com.youyu.common.constant.BaseI18nKey;
import java.util.function.Consumer;

import com.youyu.common.context.UserInfo;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import com.youyu.common.exception.AuthFailException;

/**
 * 用户上下文持有者
 * <p>
 * 基于 ThreadLocal 管理当前线程的用户信息
 * <p>
 * 典型使用场景：
 * <pre>{@code
 * // 在 Filter/Interceptor 中设置
 * UserContextHolder.setUserInfo(userInfo);
 * try {
 *     // 业务逻辑
 *     UserInfo info = UserContextHolder.getUserInfo();
 * } finally {
 *     // 清理上下文，防止内存泄漏
 *     UserContextHolder.clear();
 * }
 * }</pre>
 *
 * @author LiuWei
 * @since 2026/4/23
 */
public class UserContextHolder {

    private static final ThreadLocal<UserInfo> USER_INFO_HOLDER = new ThreadLocal<>();

    /**
     * 设置用户信息到当前线程上下文
     *
     * @param userInfo 用户信息，可以为 null
     */
    public static void setUserInfo(@Nullable UserInfo userInfo) {
        USER_INFO_HOLDER.set(userInfo);
    }

    /**
     * 获取当前线程的用户信息
     *
     * @return 用户信息，如果未登录则返回空的 UserInfo {@link UserInfo#EMPTY}
     */
    @NonNull
    public static UserInfo getUserInfo() {
        return USER_INFO_HOLDER.get() != null ? USER_INFO_HOLDER.get() : UserInfo.EMPTY;
    }

    /**
     * 清除当前线程的用户信息
     * <p>
     * <b>重要</b>：必须在请求结束时调用此方法，防止内存泄漏
     */
    public static void clear() {
        USER_INFO_HOLDER.remove();
    }

    /** 判断当前用户是否已登录 true 表示已登录，false 表示未登录 */
    public static boolean isLogin() {
        UserInfo userInfo = getUserInfo();
        return userInfo.isLogin();
    }

    /** 获取当前用户ID，如果未登录则返回 null */
    @Nullable
    public static Long getUserId() {
        UserInfo userInfo = getUserInfo();
        return userInfo.getUserId();
    }

    /**
     * 获取当前用户所属商户ID
     * @return 商户ID；0 = 平台员工，正整数 = 商户员工，null = 顾客或未登录
     */
    @Nullable
    public static Long getMerchantId() {
        return getUserInfo().getMerchantId();
    }

    /**
     * 判断当前用户是否受商户数据边界约束
     * @return true 表示只能访问本商户数据；false 表示平台员工，可见全平台数据
     */
    public static boolean isMerchantScoped() {
        UserInfo userInfo = getUserInfo();
        return userInfo.isMerchantStaff();
    }

    /**
     * 取当前用户ID，未登录抛 {@link AuthFailException}
     * <p>
     * 「操作自己」的端点一律用这个，不要把 userId 作为入参。
     * <p>
     * 未登录是<b>认证失败</b>（HTTP 401），不是「业务规则不满足」：用业务拒绝表达会让前端拿到
     * 200 + 业务码，既不触发重新登录，也让 401 指标里看不到「网关漏放行」这类故障。
     *
     * @throws AuthFailException 未登录
     */
    public static long requireUserId() {
        Long userId = getUserId();
        if (userId == null) {
            throw new AuthFailException(BaseI18nKey.NOT_LOGGED_IN);
        }
        return userId;
    }

    /**
     * 取当前用户身份ID（{@code yy_user_identity.id}），未登录抛 {@link AuthFailException}
     * <p>
     * 与 {@link #requireUserId()} 不同：资料类数据按身份ID存，订单/地址类按 userId 存。
     *
     * @throws AuthFailException 未登录
     */
    public static long requireSid() {
        Long sid = getUserInfo().getSid();
        if (sid == null) {
            throw new AuthFailException(BaseI18nKey.NOT_LOGGED_IN);
        }
        return sid;
    }

    /**
     * 填充用户信息到请求头
     * <p>供 Feign / RestTemplate / JDK HttpClient 拦截器透传身份使用。
     * <p>注意：所有值均做空值保护，任一字段为空不应导致透传失败。
     */
    public static void fillUserInfo2Header(Consumer<Pair<String, String>> consumer) {
        final UserInfo userInfo = UserContextHolder.getUserInfo();
        if (!userInfo.isLogin()) {
            return;
        }
        accept(consumer, UserContextUtils.USER_ID_HEADER, userInfo.getUserId());
        accept(consumer, UserContextUtils.SID_HEADER, userInfo.getSid());
        accept(consumer, UserContextUtils.USER_TYPE_HEADER, userInfo.getUserType());
        accept(consumer, UserContextUtils.USER_NAME_HEADER, userInfo.getUsername());
        accept(consumer, UserContextUtils.USER_ROLES_HEADER, userInfo.getRoles());
        accept(consumer, UserContextUtils.DEVICE_ID_HEADER, userInfo.getDeviceId());
        accept(consumer, UserContextUtils.MERCHANT_ID_HEADER, userInfo.getMerchantId());
        accept(consumer, UserContextUtils.IS_OWNER_HEADER, userInfo.isOwnerAccount() ? Boolean.TRUE : null);
    }

    private static void accept(Consumer<Pair<String, String>> consumer, String header, @Nullable Object value) {
        if (value == null) {
            return;
        }
        consumer.accept(Pair.of(header, String.valueOf(value)));
    }
}
