package com.youyu.user.domain.model;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.i18n.I18N;
import com.youyu.framework.datasource.mybatis.BaseDO;
import com.youyu.user.constant.UserI18nKey;
import lombok.Getter;
import lombok.Setter;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 员工资料领域模型
 * <p>
 * 平台员工与商户员工统一存放于本表，用 {@link #merchantId} 区分：
 * <ul>
 *   <li>{@code merchantId == 0} 平台员工，可见全平台数据</li>
 *   <li>{@code merchantId} 为正整数时是商户员工，只能操作本商户数据</li>
 * </ul>
 */
@Getter
@Setter
public class Employee extends BaseDO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 关联user_identity.id（Auth领域主键，用于授权） */
    private Long identityId;

    /**
     * 所属商户ID
     * <p>0 表示平台员工；正整数表示该商户的员工；null 表示无商户归属
     */
    private Long merchantId;

    /**
     * 是否商户主账号
     * <p>主账号拥有所属商户的全部数据权限，且不可被删除（避免商户把自己锁死）
     */
    private Boolean owner;

    /** 用户名 */
    private String username;

    /** 手机号 */
    private String phone;

    /** 邮箱 */
    private String email;

    /** 部门ID */
    private Long deptId;

    /** 岗位ID（引用 yy_sys_post.id） */
    private Long postId;

    /** 状态: 0-禁用, 1-启用 */
    private Integer status;

    /** 入职时间 */
    private LocalDateTime hireDate;

    /**
     * 创建员工资料
     * <p>
     * 不接收 {@code identityId}：员工先落库拿到自增主键作为业务用户ID，
     * 再由 auth 创建登录身份后回填，见 {@code EmployeeApplicationService#createEmployee}。
     *
     * @param username   用户名
     * @param phone      手机号
     * @param email      邮箱
     * @param merchantId 所属商户ID，null 表示平台员工
     * @param owner      是否商户主账号
     */
    public static Employee create(String username, String phone, String email,
                                  Long merchantId, Boolean owner) {
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException(I18N.msg(BaseI18nKey.USER_USERNAME_REQUIRED));
        }
        // 主账号必然属于某个商户，否则"主账号"概念无意义；平台员工(0)不是任何商户的主账号
        if (Boolean.TRUE.equals(owner) && (merchantId == null || merchantId == 0L)) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.EMPLOYEE_OWNER_MERCHANT_REQUIRED));
        }

        Employee employee = new Employee();
        employee.username = username;
        employee.phone = phone;
        employee.email = email;
        employee.merchantId = merchantId;
        employee.owner = Boolean.TRUE.equals(owner);
        employee.status = 1; // 默认启用
        employee.hireDate = LocalDateTime.now();
        employee.initTime(LocalDateTime.now());
        return employee;
    }

    /**
     * 回填登录身份ID
     */
    public void bindIdentityId(Long identityId) {
        if (identityId == null || identityId <= 0) {
            throw new IllegalArgumentException(I18N.msg(UserI18nKey.USER_ID_POSITIVE));
        }
        this.identityId = identityId;
    }

    /**
     * 是否平台员工
     */
    public boolean isPlatformEmployee() {
        return merchantId != null && merchantId == 0L;
    }

    /**
     * 是否商户员工
     */
    public boolean isMerchantEmployee() {
        return merchantId != null && merchantId != 0L;
    }

    /**
     * 是否商户主账号
     */
    public boolean isOwnerAccount() {
        return Boolean.TRUE.equals(owner);
    }
}
