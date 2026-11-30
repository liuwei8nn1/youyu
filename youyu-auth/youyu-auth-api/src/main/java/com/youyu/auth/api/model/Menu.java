package com.youyu.auth.api.model;

import java.lang.annotation.*;

/**
 * 菜单注解 - 用于按请求参数动态挑选权限码
 * <p>
 * <b>唯一有效的用法是写在 {@link Permission#menus()} 里</b>（即方法级）：
 * <pre>{@code
 * @Permission(value = "order", menus = {
 *         @Menu(name = "已取消", args = {"status", "3"}, value = "order:cancel"),
 *         @Menu(name = "已完成", args = {"status", "4"}, value = "order:finish")
 * })
 * public Result<Void> updateStatus(@RequestParam("status") String status) {
 *     // status=3 -> 校验 "order:cancel"
 *     // status=4 -> 校验 "order:finish"
 * }
 * }</pre>
 * <p>
 * <b>不要</b>把 {@code @Menu} 标在方法参数上：{@link PermissionCodeResolver} 只读取
 * 方法上 {@code @Permission} 的 {@code menus} 属性，从不扫描方法参数，
 * 标在参数上不会产生任何效果。
 * <p>
 * 注意：{@code args} 的匹配值取自 {@code request.getParameter}，
 * 所以受检参数必须放在 URL query string 或 form data 里，
 * 放进 {@code @RequestBody} 的 JSON 是读不到的。
 */
@Target({ElementType.PARAMETER, ElementType.FIELD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Menu {

	/**
	 * 菜单名称
	 */
	String name();

	/**
	 * 菜单参数。例如：<code>{"id", "*"}, {"type", "1"}</code>
	 * <p>成对出现 {@code {参数名, 期望值}}：
	 * <ul>
	 *   <li>{@code "*"} 表示任意非空值</li>
	 *   <li>{@code ""} 表示空值（参数缺失也算空）</li>
	 *   <li>其他表示精确匹配</li>
	 * </ul>
	 */
	String[] args() default {};

	/**
	 * 权限码后缀。仅在 {@link #value()} 为空时生效：
	 * 最终权限码 = {@code @Permission.value() + "-" + suffix}。
	 * <p>默认空串表示<b>不加后缀</b>，直接用 {@code @Permission.value()}；
	 * 不需要（也不存在）其他哨兵值。
	 */
	String suffix() default "";

	/**
	 * 权限码
	 */
	String value() default "";

}