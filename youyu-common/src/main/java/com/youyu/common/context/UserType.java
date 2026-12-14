package com.youyu.common.context;

import com.youyu.common.constant.BaseI18nKey;
import com.youyu.common.enums.ValueEnum;
import lombok.Getter;
import com.youyu.common.exception.ClientFaultException;

/**
 * 用户类型枚举
 *
 * <p>只区分「谁是用户」，不区分「用户属于哪个组织」。平台员工与商户员工
 * 都是 {@link #STAFF}，归属差异由 {@code employee.merchant_id} + 角色表达。
 * <ul>
 *   <li>{@link #UNKNOWN}  0: 未知类型，通常用于未登录或异常情况</li>
 *   <li>{@link #CUSTOMER}  1: C端顾客，用于商城、秒杀等面向消费者的业务</li>
 *   <li>{@link #STAFF}  2: 员工（平台员工 + 商户员工），用于各类后台管理</li>
 * </ul>
 *
 * <p><b>注意：</b>
 * <ul>
 *   <li>新增用户类型时，需要在数据库 {@code yy_sys_role} 表的 {@code user_type} 字段同步添加</li>
 *   <li>菜单权限通过 {@code target_user_type} 字段控制可见范围</li>
 *   <li>实体里持久化的是 {@code Integer}（{@code user_type} 列），不是枚举，所以本枚举
 *       不需要 {@code @EnumValue}，也不依赖 MyBatis-Plus</li>
 * </ul>
 */
@Getter
public enum UserType implements ValueEnum<UserType, Integer> {
    /**
     * 未知用户类型
     * <p>value: 0
     * <p>通常用于未登录或异常情况，不建议在业务中使用
     */
    UNKNOWN("unknown", "未知用户类型"),

    /**
     * 外部顾客
     * <p>value: 1
     * <p>适用场景：商城购物、参与秒杀等C端业务
     */
    CUSTOMER("customer", "外部顾客"),

    /**
     * 员工
     * <p>value: 2
     * <p>适用场景：平台后台、商户后台等 B 端管理业务
     * <p>平台员工与商户员工的区别不在这里，见 {@code employee.merchant_id}
     * （NULL 表示平台员工，非 NULL 表示该商户的员工）
     */
    STAFF("staff", "员工");

    private final Integer value;
    private final String code;
    private final String description;

    UserType(String code, String description) {
        this.value = ordinal();
        this.code = code;
        this.description = description;
    }

    public final static UserType[] CACHE = values();

    @Override
    public String getLabel() {
        return description;
    }

    public static UserType fromCode(String code) {
        for (UserType type : CACHE) {
            if (type.getCode().equals(code)) {
                return type;
            }
        }
        throw ClientFaultException.of(BaseI18nKey.USER_TYPE_INVALID,  code);
    }

    public static UserType of(Integer value) {
        if (value == null || value < 0 || value >= CACHE.length) {
            return UserType.UNKNOWN;
        }
        return CACHE[value];
    }

}
