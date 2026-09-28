package com.youyu.auth.api.model;

import java.lang.annotation.*;

import com.youyu.framework.context.UserType;

/**
 * 需要权限的注解
 * <p>
 * <b>可标在方法上，也可标在类上。</b>类级用来给整个 Controller 兜一个基础权限，
 * 方法级用来逐个细化：
 * <pre>{@code
 * @Permission(Permission.STAFF)        // 类级：整类都要员工身份
 * public class EmployeeController {
 *     @Permission("employee:view")     // 方法级：覆盖类级，要求具体业务权限码
 *     public void list() { }
 *     public void export() { }          // 无方法级注解：沿用类级的 STAFF
 * }
 * }</pre>
 * <b>方法级完全覆盖类级</b>（不合并），所以想从「整类要员工」里放行单个方法，
 * 给该方法写 {@code @Permission(Permission.LOGIN)} 即可。
 * <p>
 * <b>内置权限码</b>（{@link #NONE} / {@link #LOGIN} / {@link #CUSTOMER} /
 * {@link #STAFF} / {@link #MERCHANT}）只做本地身份判断，不回源查角色-菜单；
 * 其余为业务权限码（如 {@code user:view}），去 {@code yy_sys_menu.permission_code} 匹配。
 * 业务权限码<b>大小写不敏感</b>，与 DB 写法（统一小写）如何对得上都行。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Permission {
	/** 权限码：无需任何权限即可公开访问 */
	String NONE = "NONE";
	/** 权限码：登录用户(任意用户登录即可访问) */
	String LOGIN = "LOGIN";
	/** 权限码：外部顾客(顾客用户登录即可访问) */
	String CUSTOMER = "CUSTOMER";
	/** 权限码：员工(平台员工 + 商户员工登录即可访问) */
	String STAFF = "STAFF";
	/** 权限码：商户员工(仅 merchantId 非空的员工，商户后台入口用) */
	String MERCHANT = "MERCHANT";

	/**
	 * 具体权限码
	 * <p>
	 * <b>不要留空</b>。留空（或写 {@link #NONE}）等同「无需权限」，切面会跳过检查并打 WARN。
	 * 想表达「必须登录」请显式写 {@link #LOGIN}。
	 */
	String value() default "";

	/**
	 * 如配置了，则权限码检查通过后还会检查当前用户类型
	 */
	UserType userType() default  UserType.UNKNOWN ;

	/**
	 * 需要进行多权限管理的方法菜单数组<br>
	 * 该注解属性只能在方法上定义，否则无效
	 */
	Menu[] menus() default {};

	/** 是否为导出单独拆分权限 */
	boolean export() default false;

}