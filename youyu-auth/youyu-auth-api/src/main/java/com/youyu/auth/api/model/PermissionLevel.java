package com.youyu.auth.api.model;

import java.util.Set;

import com.youyu.common.enums.ValueEnum;
import com.youyu.common.context.UserInfo;
import com.youyu.common.context.UserType;
import jakarta.annotation.Nullable;
import lombok.Getter;

/**
 * 权限级别枚举
 * <p>
 * 维护每个权限级别允许访问的用户集合，用于快速权限判断（空间换时间）。
 * <p>
 * <b>注意</b>：权限级别只回答"哪类身份可以访问"，回答不了"能操作哪些商户数据"。
 * 后者由 {@code merchant_id} 数据边界保证，见
 * {@code MerchantTenantLineHandler}（读）+ {@code MybatisPlusMetaObjectHandler}（写）。
 *
 * @author LiuWei
 * @since 2026/9/28
 */
@Getter
public enum PermissionLevel implements ValueEnum<PermissionLevel, Integer> {

    /**
     * 无需权限，直接放行
     */
    NONE(0, "无需权限", Set.of()),

    /**
     * 只需登录即可（任意登录用户）
     */
    LOGIN(1, "仅需登录", Set.of(UserType.CUSTOMER, UserType.STAFF)),

    /**
     * 顾客专属（仅外部顾客）
     */
    CUSTOMER(2, "顾客专属", Set.of(UserType.CUSTOMER)),

    /**
     * 员工专属（平台员工 + 商户员工，平台管理入口用这个）
     */
    STAFF(3, "员工专属", Set.of(UserType.STAFF)),

    /**
     * 商户员工专属（仅 merchantId 为正整数的员工，商户后台入口用这个）
     * <p>平台员工（merchantId == 0）走 STAFF 即可
     */
    MERCHANT(4, "商户员工专属", Set.of(UserType.STAFF));

    private final int level;
    private final String label;
    private final Set<UserType> allowedUserTypes;

    PermissionLevel(int level, String label, Set<UserType> allowedUserTypes) {
        this.level = level;
        this.label = label;
        this.allowedUserTypes = allowedUserTypes;
    }

    @Override
    public Integer getValue() {
        return level;
    }

    /**
     * 根据 code 获取枚举
     */
    public static PermissionLevel fromCode(String code) {
        if (code == null || code.trim().isEmpty()) {
            return NONE;
        }
        for (PermissionLevel level : values()) {
            if (level.name().equalsIgnoreCase(code)) {
                return level;
            }
        }
        return NONE;
    }

    /**
     * 检查指定的用户类型是否有此权限级别的访问权
     * <p>
     * 仅依据身份类型判断，不含商户维度。需要商户维度的场景请用
     * {@link #isAllowed(UserInfo)}。
     *
     * @param userType 用户类型
     * @return true-有权限, false-无权限
     */
    public boolean isAllowed(@Nullable UserType userType) {
        if (this == NONE) {
            return true;
        }
        if (userType == null) {
            return false;
        }
        return allowedUserTypes.contains(userType);
    }

    /**
     * 检查登录用户是否满足此权限级别
     *
     * @param userInfo 登录用户信息，未登录时传 null
     * @return true-有权限, false-无权限
     */
    public boolean isAllowed(@Nullable UserInfo userInfo) {
        if (this == NONE) {
            return true;
        }
        if (userInfo == null || !userInfo.isLogin()) {
            return false;
        }
        if (this == MERCHANT) {
            return userInfo.isMerchantStaff();
        }
        return isAllowed(UserType.of(userInfo.getUserType()));
    }

    /**
     * 静态方法：检查用户是否满足任一权限级别要求
     *
     * @param requiredLevels 要求的权限级别集合
     * @param userInfo      登录用户信息，未登录时传 null
     * @return true-满足权限, false-不满足
     */
    public static boolean hasPermission(Set<PermissionLevel> requiredLevels, @Nullable UserInfo userInfo) {
        if (requiredLevels == null || requiredLevels.isEmpty()) {
            return false;
        }
        if (userInfo == null || !userInfo.isLogin()) {
            return requiredLevels.contains(NONE);
        }
        for (PermissionLevel requiredLevel : requiredLevels) {
            if (requiredLevel.isAllowed(userInfo)) {
                return true;
            }
        }
        return false;
    }
}
