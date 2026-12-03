package com.youyu.user.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.youyu.common.crypto.EncryptedField;
import com.youyu.framework.datasource.mybatis.LogicDeleteBaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.time.LocalDate;

/**
 * 用户资料持久化对象
 * <p>
 * 逻辑删除：与 {@code yy_employee} 同生命周期。删员工时三条记录（员工 / 身份 / 资料）一起打
 * {@code delete_time}，保证软删的档案不会指向一条已经消失的资料。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("yy_user_profile")
public class UserProfileDO extends LogicDeleteBaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long identityId; // 关联 yy_user_identity.id（Auth领域主键）
    private String username; // 用户名（用于登录）
    private String nickname;
    private String avatar;
    private String email; // 邮箱（可用于登录）
    @TableField(exist = false)
    @EncryptedField(context = UserProfileDO.PHONE_CONTEXT,
            deterministic = UserProfileDO.PHONE_DETERMINISTIC,
            cipherField = UserProfileDO.PHONE_CIPHER_FIELD)
    private String phone; // 手机号（明文，业务使用，不落库）
    @TableField(UserProfileDO.PHONE)
    private String phoneEncrypted; // 手机号密文，落库 phone 列，框架维护勿直接读
    private Integer gender;
    private LocalDate birthday; // DATE 列，无时刻
    private String signature;

    public static final String IDENTITY_ID = "identity_id";
    public static final String USERNAME = "username";
    public static final String PHONE = "phone";
    public static final String EMAIL = "email";

    /** phone 字段的加密上下文，密钥派生参数，永久不可修改 */
    public static final String PHONE_CONTEXT = "user.profile.phone";

    /** phone 字段是否确定性加密，与注解、查询入参加密保持一致，勿单独修改 */
    public static final boolean PHONE_DETERMINISTIC = true;

    /** phone 密文字段名，与 @EncryptedField#cipherField 引用保持一致 */
    public static final String PHONE_CIPHER_FIELD = "phoneEncrypted";
}
