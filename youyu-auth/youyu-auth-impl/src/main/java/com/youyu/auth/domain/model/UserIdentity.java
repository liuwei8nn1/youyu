package com.youyu.auth.domain.model;

import com.youyu.auth.api.constant.AuthI18nKey;
import com.youyu.common.exception.DomainException;
import com.youyu.common.i18n.I18N;
import com.youyu.common.util.PasswordUtil;
import com.youyu.common.validator.PasswordPolicy;
import com.youyu.common.context.UserType;
import com.youyu.framework.datasource.mybatis.BaseDO;
import lombok.Getter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

import lombok.Setter;

/**
 * 用户身份聚合根 - 统一管理登录凭证
 */
@Getter
@Setter
public class UserIdentity extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;


    @Getter
    private Long userId;
    @Getter
    private String username;
    @Getter
    private String password;
    /**
     * 用户类型
     * @see UserType
     */
    @Getter
    private Integer userType;

    /**
     * 所属商户ID：{@code 0} = 平台员工，正整数 = 该商户员工，{@code null} = C 端顾客
     * <p>
     * 与 {@code yy_employee.merchant_id} 保持一致（员工档案是唯一真相，
     * 建号时由 user 服务显式传入）。冗余到这里是为了让角色归属校验
     * 在 auth 内部闭环，不必回查 user 服务。
     */
    @Getter
    private Long merchantId;

    @Getter
    private Boolean enabled;

    /**
     * 是否必须先修改密码
     * <p>
     * 管理员创建账号 / 管理员重置密码后置 true：初始密码由别人设定，必须先改掉才算「自己的账号」。
     * 自助注册为 false（密码是自己设的）。改密成功后清 0。
     */
    @Getter
    private Boolean mustChangePassword;

    // 包级私有构造函数，供MapStruct使用
    UserIdentity() {
    }

    public static final String USER_ID = "user_id";
    public static final String USER_TYPE = "user_type";
    public static final String MERCHANT_ID = "merchant_id";


    /**
     * 创建新用户身份（无商户归属，C 端顾客场景）
     *
     * @param userId            业务用户ID，可为 null
     * @param username          用户名
     * @param encryptedPassword 已加密的密码
     * @param userType          用户类型
     */
    public static UserIdentity create(Long userId, String username, String encryptedPassword, UserType userType) {
        return create(userId, username, encryptedPassword, userType, null);
    }

    /**
     * 创建新用户身份
     * <p>
     * 员工场景下 {@code userId} 由 user 服务先落库后传入（等于 {@code yy_employee.id}）；
     * 顾客注册场景下业务实体由 auth 自己创建，插入后通过 {@link #bindUserId(Long)} 回填。
     *
     * @param userId            业务用户ID（员工场景下等于 {@code yy_employee.id}），可为 null
     * @param username          用户名
     * @param encryptedPassword 已加密的密码
     * @param userType          用户类型
     * @param merchantId        所属商户ID；平台员工为 0，商户员工为正整数，顾客为 null
     */
    public static UserIdentity create(Long userId, String username, String encryptedPassword,
                                      UserType userType, Long merchantId) {
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_USERNAME_REQUIRED));
        }
        if (encryptedPassword == null || encryptedPassword.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_PASSWORD_REQUIRED));
        }
        if (userType == null) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_USER_TYPE_REQUIRED));
        }

        UserIdentity identity = new UserIdentity();
        identity.userId = userId;
        identity.username = username;
        identity.password = encryptedPassword;
        identity.userType = userType.getValue();
        identity.merchantId = merchantId;
        identity.enabled = true;
        // 自助注册：密码由本人设置，不存在「初始密码」问题
        identity.mustChangePassword = false;
        identity.initTime(LocalDateTime.now());
        return identity;
    }

    /**
     * 绑定业务用户ID（仅允许绑定一次）
     *
     * @param userId 业务用户ID
     */
    public void bindUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_BIZ_USER_ID_POSITIVE));
        }
        if (this.userId != null) {
            throw new DomainException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_BIZ_USER_ID_BOUND));
        }
        this.userId = userId;
    }

    /**
     * 从数据库恢复聚合根
     */
    public static UserIdentity restore(Long id, Long userId, String username, String password,
                                       Integer userType, Long merchantId, Boolean enabled,
                                       Boolean mustChangePassword,
                                       LocalDateTime createTime, LocalDateTime updateTime) {
        UserIdentity identity = new UserIdentity();
        identity.setId(id);
        identity.userId = userId;
        identity.username = username;
        identity.password = password;
        identity.userType = userType;
        identity.merchantId = merchantId;
        identity.enabled = enabled != null ? enabled : true;
        identity.mustChangePassword = Boolean.TRUE.equals(mustChangePassword);
        identity.setCreateTime(createTime);
        identity.setUpdateTime(updateTime);
        return identity;
    }

    /**
     * 验证密码
     */
    public boolean verifyPassword(String rawPassword, String encryptedPassword) {
        return com.youyu.common.util.PasswordUtil.matches(rawPassword, encryptedPassword);
    }

    /**
     * 加密密码（用于创建用户时）
     *
     * @param rawPassword 原始密码
     * @return 加密后的密码
     */
    public static String encryptPassword(String rawPassword) {
        return PasswordUtil.encode(rawPassword);
    }

    /**
     * 修改密码
     */
    public void changePassword(String newEncryptedPassword) {
        if (newEncryptedPassword == null || newEncryptedPassword.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_PASSWORD_NEW_REQUIRED));
        }
        this.password = newEncryptedPassword;
    }

    /**
     * 管理员重置密码：改密后强制用户下次登录先改密码
     * <p>
     * 初始密码由管理员口头/IM 告知，等同于「别人知道你的密码」，必须强制换掉。
     */
    public void resetPasswordByAdmin(String newEncryptedPassword) {
        changePassword(newEncryptedPassword);
        this.mustChangePassword = true;
    }

    /**
     * 标记必须修改密码（管理员创建账号时使用）
     */
    public void markMustChangePassword() {
        this.mustChangePassword = true;
    }

    /**
     * 是否需要强制修改密码
     */
    public boolean isMustChangePassword() {
        return Boolean.TRUE.equals(this.mustChangePassword);
    }

    /**
     * 修改密码（包含原密码验证）
     *
     * @param oldRawPassword 原密码（明文）
     * @param newRawPassword 新密码（明文）
     */
    public void changePasswordWithVerification(String oldRawPassword, String newRawPassword) {
        // 1. 验证原密码
        if (oldRawPassword == null || oldRawPassword.isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_PASSWORD_OLD_REQUIRED));
        }
        if (!verifyPassword(oldRawPassword, this.password)) {
            throw new IllegalArgumentException(I18N.msg(AuthI18nKey.AUTH_PASSWORD_OLD_MISMATCH));
        }

        // 2. 验证新密码
        PasswordPolicy.validate(newRawPassword);

        // 3. 加密并更新
	    this.password = encryptPassword(newRawPassword);
        // 4. 改密成功 = 账号已「交接」给本人，强制改密标记清除
        this.mustChangePassword = false;
    }

    /**
     * 禁用用户
     */
    public void disable() {
        if (!this.enabled) {
            throw new DomainException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_ALREADY_DISABLED));
        }
        this.enabled = false;
    }

    /**
     * 启用用户
     */
    public void enable() {
        if (this.enabled) {
            throw new DomainException(I18N.msg(AuthI18nKey.AUTH_IDENTITY_ALREADY_ENABLED));
        }
        this.enabled = true;
    }

    /**
     * 检查用户是否可用
     */
    public boolean isActive() {
        return Boolean.TRUE.equals(this.enabled);
    }

    /**
     * 检查是否为员工（平台员工 + 商户员工）
     * <p>平台与商户的归属差异不在 userType，而在 {@code employee.merchant_id}
     */
    public boolean isStaff() {
        return Objects.equals(UserType.STAFF.getValue(), this.userType);
    }

    /**
     * 检查是否为外部顾客
     */
    public boolean isCustomer() {
        return Objects.equals(UserType.CUSTOMER.getValue(), this.userType);
    }
}
