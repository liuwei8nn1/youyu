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
	 * <b>不要留空</b>。留空（或写 {@link #NONE}）等同「无需权限」，切面会跳过检查
	 * （<b>连登录都不校验，即匿名可访问</b>），并按 ERROR 记账（同一方法只报一次）。
	 * 想表达「必须登录」请显式写 {@link #LOGIN}。
	 * <p>
	 * 用 {@link #menus()} 做多权限分流时，<b>本属性仍必须写一段兜底码</b>：
	 * 它是「所有 Menu 都不匹配」时的返回值，留空就会让漏带参数直接变成公开接口。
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

	/**
	 * 是否为导出单独拆分权限。
	 * <p>
	 * 仅在请求携带 {@code export=1}（或 {@code export=true}）时生效，
	 * 此时权限码由 {@link #value()} 追加 {@code :export} 得到：
	 * <pre>{@code
	 * // 方式1：导出复用查询权限
	 * @Permission("employee:view")                          // 导出仍校验 employee:view
	 *
	 * // 方式2：导出单独授权（自动追加）
	 * @Permission(value = "employee:view", export = true)   // 导出校验 employee:view:export
	 *
	 * // 方式3：导出单独授权（显式声明，优先级最高）
	 * @Permission(value = "employee:view", menus = {
	 *         @Menu(name = "导出", args = {"export", "1"}, value = "employee:export")
	 * })
	 * }</pre>
	 * <b>纯追加，不解析段数</b>：value 写什么就在其后接 {@code :export}，所以 value 必须写全。
	 * 同一资源若混用 {@code employee} 与 {@code employee:view} 两种写法，会得到
	 * {@code employee:export} 和 {@code employee:view:export} 两个不同的码。
	 * <p>
	 * 配置了 {@link #menus()} 且匹配成功时，本属性<b>不参与</b>推导——显式声明永远压过约定。
	 */
	boolean export() default false;

}